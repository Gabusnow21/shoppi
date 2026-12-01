package com.shoppi

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.shoppi.ui.navigation.Routes
import com.shoppi.ui.navigation.ShoppiNavGraph
import com.shoppi.ui.theme.ShoppiTheme
import com.shoppi.ui.theme.ThemeMode

/** Activity única; toda la UI vive en Compose (Navigation-Compose). */
class MainActivity : ComponentActivity() {

    /**
     * La app ya está abierta y llega un push: se relanza la actividad con una
     * tarea limpia para que el NavGraph arranque en el ticket/inventario y no
     * restaure la pantalla anterior.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val fresh = Intent(intent).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(fresh)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val container = (application as ShoppiApp).container

        val pushType = intent?.getStringExtra("push_type")
        val startDestination = when (pushType) {
            "VENTA_CONFIRMADA" -> {
                val ventaId = intent?.getLongExtra("ventaId", -1L) ?: -1L
                if (ventaId > 0) Routes.ticket(ventaId) else Routes.DASHBOARD
            }
            "STOCK_BAJO" -> Routes.INVENTARIO
            else -> if (container.session.haySesion()) Routes.DASHBOARD else Routes.LOGIN
        }

        setContent {
            val themeMode by container.tema.modo.collectAsState()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            ShoppiTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    ShoppiNavGraph(startDestination = startDestination)
                }
            }
        }
    }
}
