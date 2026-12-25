package io.github.aacero.strata

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import io.github.aacero.strata.ui.MainScreen
import io.github.aacero.strata.ui.state.DashboardViewModel
import io.github.aacero.strata.ui.theme.StrataTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val app = application as StrataApplication
        val factory = DashboardViewModel.Factory(app, app.repository)
        val viewModel = ViewModelProvider(this, factory)[DashboardViewModel::class.java]

        setContent {
            StrataTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }
}
