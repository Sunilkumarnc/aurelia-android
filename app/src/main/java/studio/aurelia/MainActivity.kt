package studio.aurelia

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModelProvider
import studio.aurelia.ui.AureliaApp
import studio.aurelia.ui.JournalViewModel

class MainActivity : ComponentActivity() {
    // Bind the model to the same Application and journal as the widget and receivers.
    private val model by viewModels<JournalViewModel> {
        ViewModelProvider.AndroidViewModelFactory(application)
    }
    private var destination by mutableStateOf<String?>(null)
    private fun route(intent:Intent) {
        if(intent.action==studio.aurelia.gates.GATE_ACTION) {
            val id=intent.data?.lastPathSegment ?:return
            if(id in studio.aurelia.domain.GateSafety.entertainment) destination="gate:$id"
            return
        }
        if(intent.action==TODAY) destination=when {
            intent.getBooleanExtra("capture",false) -> "capture"
            intent.getBooleanExtra("focus",false) -> "focus"
            else -> intent.getStringExtra("task") ?: "today"
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(clear), SystemBarStyle.dark(clear))
        route(intent)
        setContent {
            AureliaApp(model, destination) {
                destination=null
                setIntent(Intent(intent).setAction(Intent.ACTION_MAIN))
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        route(intent)
    }
    override fun onResume() {
        super.onResume()
        model.resume()
    }
    companion object {
        private const val TODAY = "studio.aurelia.TODAY"
        fun todayIntent(context: Context) = Intent(context, MainActivity::class.java)
            .setAction(TODAY).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
