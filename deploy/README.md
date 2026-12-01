# Despliegue del backend con Docker + Traefik

Runbook para levantar la API de Shoppi en el VPS que ya tiene Traefik.
La app Android no se sirve desde aquí: solo consume `https://api.<dominio>/api/`.

## Requisitos

- Docker y el plugin `docker compose` instalados.
- Traefik funcionando y conectado a una red Docker externa.
- Dominio en Cloudflare con el registro `api.<dominio>` apuntando al VPS.
- Cuenta de servicio de Firebase (`serviceAccount-shoppi.json`).

## 1. Descubrir la configuración de Traefik

```bash
docker ps --format '{{.Names}}\t{{.Image}}' | grep -i traefik
docker inspect <traefik> \
  --format '{{range $n,$v := .NetworkSettings.Networks}}{{$n}}{{"\n"}}{{end}}'
docker inspect <traefik> --format '{{json .Config.Labels}}' | jq
docker logs <traefik> 2>&1 | grep -iE 'certresolver|acme|entrypoint' | tail -20
dig +short api.<dominio>
```

Con eso se completa `.env`:

| Variable | Ejemplo |
|---|---|
| `TRAEFIK_NETWORK` | `traefik_default` |
| `TRAEFIK_ENTRYPOINT` | `websecure` |
| `TRAEFIK_CERT_RESOLVER` | `letsencrypt` |
| `API_DOMAIN` | `api.tudominio.com` |

Si `api.<dominio>` está en proxy naranja de Cloudflare y Traefik usa HTTP-01,
poné el subdominio temporalmente en **DNS only (gris)** para emitir el
certificado; si ya usás DNS-01, no hace falta.

## 2. Archivos que se copian por `scp`

El código y este compose se traen con Git. Por `scp` van solo los secretos:

### Obligatorio

| Archivo local | Destino en el VPS |
|---|---|
| `serviceAccount-shoppi.json` | `/opt/shoppi/deploy/secrets/serviceAccount-shoppi.json` |

### Opcional

| Archivo | Destino | Cuándo |
|---|---|---|
| `.env` preparado en tu PC | `/opt/shoppi/deploy/.env` | Si no querés escribirlo con `nano` en el VPS |
| `app-release.apk` | `/opt/shoppi/deploy/downloads/` | Solo si servís la descarga desde el VPS |
| `shoppi.sql` (`pg_dump`) | `/opt/shoppi/` | Solo si migrás datos de desarrollo |

```bash
ssh usuario@vps "mkdir -p /opt/shoppi/deploy/secrets /opt/shoppi/deploy/downloads"

scp ~/Descargas/serviceAccount-shoppi.json \
  usuario@vps:/opt/shoppi/deploy/secrets/

# Opcional
scp ~/shoppi-deploy.env usuario@vps:/opt/shoppi/deploy/.env

ssh usuario@vps \
  "chmod 600 /opt/shoppi/deploy/secrets/serviceAccount-shoppi.json /opt/shoppi/deploy/.env"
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

## 3. Levantar el backend

```bash
ssh usuario@vps
cd /opt/shoppi
git fetch origin
git checkout feature/release-prep
git pull origin feature/release-prep

cd deploy
cp env.example .env       # si no lo copiaste por scp
nano .env                 # completar secretos y datos de Traefik

docker compose up -d --build
docker compose ps
docker compose logs -f api
```

Esperar el log `Started ShoppiApplication` y verificar:

```bash
curl -fsS https://api.<dominio>/api/ping
curl -fsS https://api.<dominio>/actuator/health
```

## 4. Actualizaciones

```bash
cd /opt/shoppi
git pull origin feature/release-prep
cd deploy
docker compose up -d --build
```

El volumen `shoppi-db` conserva los datos. `001_init.sql` solo se ejecuta si el
volumen está vacío.

## 5. Troubleshooting

| Síntoma | Causa probable |
|---|---|
| Traefik devuelve 404 | `TRAEFIK_NETWORK` incorrecta o falta `traefik.enable=true` |
| 502 Bad Gateway | La API no arrancó: `docker compose logs -f api` |
| Error de certificado | `TRAEFIK_CERT_RESOLVER` / `TRAEFIK_ENTRYPOINT` no coinciden |
| `validate` falla al arrancar | El SQL no coincide con las entidades JPA |
| Postgres rechaza credenciales | El volumen ya existía con otra clave |
| La API no encuentra la service account | Falta el archivo en `deploy/secrets/` o la ruta del `.env` |

## 6. Seguridad

- `.env` y `secrets/` no se versionan (`chmod 600`).
- La API no publica `8080` al host; solo Traefik la alcanza.
- Después de verificar, cerrar `/actuator/**` al público.
- El VPS es casero: si se corta la luz o internet, la API deja de responder.

## 7. Recordatorio de cierre

Antes de dar la entrega por terminada:

- [ ] `serviceAccount-shoppi.json` copiado a `deploy/secrets/`.
- [ ] `.env` completo y con `chmod 600`.
- [ ] `api.<dominio>` responde `UP` por HTTPS.
- [ ] APK release probado contra la API de producción.
- [ ] APK publicado en Firebase App Distribution y/o GitHub Releases.
