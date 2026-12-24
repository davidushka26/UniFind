package ru.unifind

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel

class UniFindViewModel(
    application: Application,
) : AndroidViewModel(application) {
    val client = ClientModel(AndroidLoginStore(application))

    override fun onCleared() = client.close()
}

class MainActivity : ComponentActivity() {
    private val retained by viewModels<UniFindViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        setContent {
            val model = retained.client
            BackHandler(model.canBack || model.writing || model.showFilters.value) { model.back() }
            App(model, androidLayout = true)
        }
    }
}
