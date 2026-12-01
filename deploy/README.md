# Despliegue del backend con Docker + Cloudflare Tunnel + Traefik

Runbook para levantar la API de Shoppi en este VPS. La app Android no se sirve
desde aquí: solo consume `https://apishoppi.<dominio>/api/`.

## Arquitectura

El VPS está en una conexión domiciliaria **sin puertos entrantes** (80/443 no son
alcanzables desde Internet). Todo el tráfico público entra por un **túnel de
Cloudflare** (`cloudflared`) que ya corre como servicio systemd en el VPS y se
gestiona desde Zero Trust.

```
Android
  └─ https://apishoppi.<dominio>   (TLS terminado en Cloudflare)
       └─ túnel cloudflared
            └─ http://localhost:80  (Traefik, entrypoint web)
                 └─ shoppi-api:8080 (red proxy-network)
                      └─ shoppi-db:5432 (red interna)
```

- Cloudflare termina el TLS y crea el registro DNS proxied (naranja).
- Traefik enruta por `Host(...)` al contenedor de la API.
- El origen **no usa certificado ni certresolver**: no hace falta Let's Encrypt.
- La API no publica `8080` al host.

## Requisitos

- Docker y el plugin `docker compose`.
- Traefik funcionando y conectado a la red `proxy-network`.
- El túnel de Cloudflare existente (el mismo que sirve `gestor`, `miagua`, `pdf`).
- Cuenta de servicio de Firebase (`serviceAccount-shoppi.json`).

## 1. Configuración de Traefik y del túnel

Comprobar Traefik:

```bash
docker ps --format '{{.Names}}\t{{.Image}}' | grep -i traefik
docker inspect traefik_proxy \
  --format '{{range $n,$v := .NetworkSettings.Networks}}{{$n}}{{"\n"}}{{end}}'
docker network ls
```

En este VPS la configuración es:

| Variable | Valor |
|---|---|
| `TRAEFIK_NETWORK` | `proxy-network` |
| `TRAEFIK_ENTRYPOINT` | `web` |
| `API_DOMAIN` | `apishoppi.edumathsv.work` |

No se define `TRAEFIK_CERT_RESOLVER`: el TLS lo termina Cloudflare.

## 2. DNS y túnel (Cloudflare)

En **Zero Trust → Networks → Tunnels**, elegir el túnel existente y agregar un
**Public Hostname**:

- Subdomain: `apishoppi`
- Domain: `edumathsv.work`
- Path: vacío
- Service: `HTTP` → `localhost:80`

Cloudflare crea automáticamente un **CNAME proxied** hacia
`<tunnel-id>.cfargotunnel.com`.

> **No crear un registro A gris** apuntando a la IP pública del VPS: los puertos
> 80/443 no son alcanzables desde Internet. Si ya existe uno, borrarlo.

Verificar que el DNS resuelve a Cloudflare y no a la IP del VPS:

```bash
dig +short apishoppi.edumathsv.work
# esperado: 104.x / 172.x / 188.x
```

## 3. Archivos que se copian por `scp`

El código se trae con Git. Por `scp` van solo los secretos:

### Obligatorio

| Archivo local | Destino en el VPS |
|---|---|
| `serviceAccount-shoppi.json` | `<repo>/deploy/secrets/serviceAccount-shoppi.json` |

### Opcional

| Archivo | Destino | Cuándo |
|---|---|---|
| `.env` preparado en tu PC | `<repo>/deploy/.env` | Si no querés escribirlo con `nano` en el VPS |
| `app-release.apk` | `<repo>/deploy/downloads/` | Solo si servís la descarga desde el VPS |
| `shoppi.sql` (`pg_dump`) | `<repo>/` | Solo si migrás datos de desarrollo |

```bash
ssh usuario@vps "mkdir -p <repo>/deploy/secrets <repo>/deploy/downloads"

scp ~/Descargas/serviceAccount-shoppi.json \
  usuario@vps:<repo>/deploy/secrets/

# Opcional
scp ~/shoppi-deploy.env usuario@vps:<repo>/deploy/.env

ssh usuario@vps \
  "chmod 600 <repo>/deploy/secrets/serviceAccount-shoppi.json <repo>/deploy/.env"
```

El contenedor corre con el mismo UID/GID que el usuario del VPS para poder leer
el secret con permisos `600`. Verificar en `.env`:

```bash
id -u   # → APP_UID
id -g   # → APP_GID
```

Si el usuario del VPS no es `1000`, ajustar `APP_UID` y `APP_GID` en `.env`.
El archivo `serviceAccount-shoppi.json` debe pertenecer a ese usuario.

**No se copian:** `google-services.json`, el keystore `.jks`, `android/` ni
`docs/`. El keystore queda solo en la PC que firma el APK.

## 4. Levantar el backend

> En este VPS el checkout está en `/home/homelab/pruebas/Shoppi/shoppi`.

```bash
cd <repo>
git fetch origin
git checkout feature/release-prep
git pull origin feature/release-prep

cd deploy
cp env.example .env       # si no lo copiaste por scp
nano .env                 # completar secretos y datos del túnel

docker compose config -q
docker compose up -d --build
docker compose ps
docker compose logs -f api
```

Esperar el log `Started ShoppiApplication` y verificar:

```bash
curl -fsS https://apishoppi.edumathsv.work/api/ping
curl -fsS https://apishoppi.edumathsv.work/actuator/health
```

Esperado: `{"status":"UP",...}` y `{"status":"UP"}`. Los headers deben mostrar
`server: cloudflare` y `cf-ray`.

## 5. Actualizaciones

```bash
cd <repo>
git pull origin feature/release-prep
cd deploy
docker compose up -d --build
```

El volumen `shoppi_shoppi-db` conserva los datos. `001_init.sql` solo se ejecuta
si el volumen está vacío.

## 6. Troubleshooting

| Síntoma | Causa probable |
|---|---|
| 521 / 522 / 1033 desde Cloudflare | Falta el Public Hostname o el túnel está caído (`systemctl status cloudflared`) |
| 404 desde Cloudflare/Traefik | Router en entrypoint incorrecto: debe ser `web` porque el túnel apunta a `:80` |
| 404 con el resto de los sitios OK | `TRAEFIK_NETWORK` incorrecta o la API no está en `proxy-network` |
| 502 Bad Gateway | La API no arrancó: `docker compose logs -f api` |
| `validate` falla al arrancar | El SQL no coincide con las entidades JPA |
| Postgres rechaza credenciales | El volumen ya existía con otra clave |
| La API no encuentra la service account | Falta el archivo en `deploy/secrets/` o la ruta del `.env` |
| Error de certificado | No aplica en este esquema: el TLS lo termina Cloudflare; no configurar `certresolver` |

Nota: el contenedor de Traefik de este VPS tiene un problema preexistente de DNS
(`/etc/resolv.conf` sin upstream), por lo que **no puede emitir certificados
Let's Encrypt**. Por eso este despliegue no usa TLS en el origen. Si algún día se
necesita, hay que corregir el DNS del contenedor de Traefik (por ejemplo,
reiniciándolo en una ventana de mantenimiento) antes de agregar un router
`websecure`.

## 7. Seguridad

- `.env` y `secrets/` no se versionan (`chmod 600`).
- La API no publica `8080` al host.
- La única entrada pública es el túnel de Cloudflare; el tramo túnel→Traefik es
  localhost.
- Solo `/actuator/health` es público; el resto de `/actuator/**` requiere
  autenticación.
- El VPS es casero: si se corta la luz o internet, la API deja de responder.

## 8. Recordatorio de cierre

- [ ] `serviceAccount-shoppi.json` copiado a `deploy/secrets/`.
- [ ] `.env` completo y con `chmod 600`.
- [ ] Public Hostname del túnel → `http://localhost:80`.
- [ ] DNS proxied (naranja), sin A gris a la IP del VPS.
- [ ] `https://apishoppi.<dominio>/api/ping` responde `UP`.
- [ ] APK release probado contra la API de producción.
- [ ] APK publicado en Firebase App Distribution y/o GitHub Releases.
