package boolgasoft.driss

import boolgasoft.driss.pref.ConnectPref

/**
 * What the connection asks of the screen in front: the pairing code, a decision. Called on the
 * main thread; the screen registers with App.setConnectionEvents while it is shown.
 */
interface ConnectionEvents {
    /**
     * The computer [computer] shows a code: ask for it, then App.submitPairingCode, or
     * App.cancelPairing. [note]: what to say first (a wrong code...), null the first time.
     */
    fun askPairingCode(computer: String, note: String?)

    /**
     * The computer of [entry] no longer presents the key kept at pairing: say it, and let the
     * user pair it again (App.forgetServerKey) or stop there.
     */
    fun serverKeyChanged(entry: ConnectPref)

    /** The connection was lost, not closed on purpose: nothing is held on the computer any more. */
    fun connectionLost()
}
