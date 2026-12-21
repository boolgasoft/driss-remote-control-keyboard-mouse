package boolgasoft.driss.pref

import android.content.SharedPreferences
import boolgasoft.driss.security.PhoneKey
import boolgasoft.driss.security.TlsConnection
import java.io.IOException

abstract class ConnectPref : Comparable<ConnectPref> {

    var name = ""

    /**
     * The fingerprint of the computer's key, kept at pairing (hexadecimal); null while not
     * paired: the next connection asks for the code shown on the computer.
     */
    var serverKey: String? = null

    /** The TLS version of the last connection ("TLSv1.3"), null before the first. */
    var tlsVersion: String? = null

    open fun save(editor: SharedPreferences.Editor, position: Int) {
        editor.putString("connection_${position}_name", name)
        editor.putString("connection_${position}_server_key", serverKey)
        editor.putString("connection_${position}_tls", tlsVersion)
        // the password of the protocols before 7: no longer sent anywhere
        editor.remove("connection_${position}_password")
    }

    /** Connects through TLS, presenting [key] and expecting [serverKey] (any key when null). */
    @Throws(IOException::class)
    abstract fun connect(key: PhoneKey.Loaded): TlsConnection

    /** Where the computer is reached, as the user typed it ("192.168.1.17:64788"). */
    abstract fun address(): String

    override fun compareTo(other: ConnectPref): Int = name.compareTo(other.name)

    companion object {
        fun load(preferences: SharedPreferences, position: Int): ConnectPref {
            val lConnection = TcpConnectPref.load(preferences, position)
            lConnection.name = preferences.getString("connection_${position}_name", null) ?: ""
            lConnection.serverKey = preferences.getString("connection_${position}_server_key", null)
            lConnection.tlsVersion = preferences.getString("connection_${position}_tls", null)
            return lConnection
        }
    }
}
