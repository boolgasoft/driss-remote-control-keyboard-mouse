package boolgasoft.driss.release

import boolgasoft.driss.protocol.ProgramVersion
import kotlin.jvm.JvmStatic

/**
 * What the app says of a newer release: offer it, or ask first for the servers it could no
 * longer talk to.
 *
 * The phone may be the computer's only keyboard and mouse: an app that no longer speaks the
 * protocol of a server could not even drive that server's update. So the app is never offered
 * when it would be incompatible with a server it knows, however old: those servers come first.
 * The other way round is harmless: a server updated first that no longer speaks the old app's
 * protocol says so, and the phone updates itself, without the computer.
 */
sealed class AppUpdateAdvice {

    /** Nothing newer than this app, or nothing known yet. */
    object None : AppUpdateAdvice()

    /** The release can be installed. */
    class Offer(val release: Release) : AppUpdateAdvice()

    /**
     * [servers] (their names in the app's list, sorted, and the last version seen of each) must
     * be updated before the app.
     */
    class ServersFirst(val release: Release, val servers: Map<String, ProgramVersion>) : AppUpdateAdvice()

    companion object {
        /**
         * The advice for [app], given the latest [release], the versions of its app ([newApp],
         * from versions.json; null when the release has none), and the last version seen of
         * each server of the app's list ([servers], by name; a server never reached is left out).
         *
         * Without [newApp], a server older than the release comes first: it may be needed.
         */
        @JvmStatic
        fun advise(app: ProgramVersion, release: Release?, newApp: ProgramVersion?,
                   servers: Map<String, ProgramVersion>): AppUpdateAdvice {
            if (release == null || !release.isNewerThan(app)) {
                return None
            }
            val lFirst = servers.filter { (_, lServer) ->
                if (newApp != null) newApp.negotiate(lServer) == 0 else release.isNewerThan(lServer)
            }.toList().sortedBy { (lName, _) -> lName }.toMap()
            return if (lFirst.isEmpty()) Offer(release) else ServersFirst(release, lFirst)
        }
    }
}
