package studio.aurelia.intelligence

import android.os.Build
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** Only an already available on-device model is eligible. No download or network fallback. */
class Nano : LocalModel {
    override suspend fun ready(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        return try {
            withTimeoutOrNull(7_000) {
                val client = Generation.getClient()
                try { client.checkStatus() == FeatureStatus.AVAILABLE } finally { client.close() }
            } == true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false } catch (_: LinkageError) { false }
    }

    override suspend fun respond(prompt: String): String = withTimeout(60_000) {
        val client = Generation.getClient()
        try {
            check(client.checkStatus() == FeatureStatus.AVAILABLE)
            client.generateContent(prompt).candidates.firstOrNull()?.text.orEmpty()
        } finally { client.close() }
    }
}
