package boolgasoft.driss.pref

import android.content.SharedPreferences
import boolgasoft.driss.protocol.CommandConnection
import boolgasoft.driss.security.PhoneKey
import boolgasoft.driss.security.TlsConnection
import java.io.IOException

class TcpConnectPref : ConnectPref() {

    var host = ""
    var port = CommandConnection.DEFAULT_PORT

    override fun save(editor: SharedPreferences.Editor, position: Int) {
        super.save(editor, position)
        editor.putString("connection_${position}_host", host)
        editor.putInt("connection_${position}_port", port)
    }

    override fun address(): String = "$host:$port"

    @Throws(IOException::class)
    override fun connect(key: PhoneKey.Loaded): TlsConnection =
        TlsConnection.connect(host, port, key.keys, key.publicKey, serverKey)

    companion object {
        fun load(preferences: SharedPreferences, position: Int): TcpConnectPref {
            val lConnection = TcpConnectPref()
            lConnection.host = preferences.getString("connection_${position}_host", null) ?: ""
            lConnection.port = preferences.getInt("connection_${position}_port", 0)
            return lConnection
        }
    }
}
