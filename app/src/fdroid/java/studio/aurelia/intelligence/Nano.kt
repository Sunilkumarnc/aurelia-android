package studio.aurelia.intelligence

/**
 * F-Droid flavor stub: the proprietary ML Kit / AICore dependency is not
 * included, so the on-device model always reports unavailable and the
 * intelligence UI stays hidden. Manual workflows are unaffected.
 */
class Nano : LocalModel {
    override suspend fun ready(): Boolean = false
    override suspend fun respond(prompt: String): String = ""
}
