package boolgasoft.driss.ui.activity

import android.os.Bundle
import android.view.MenuItem
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import boolgasoft.driss.R
import boolgasoft.driss.pref.ConnectPref
import boolgasoft.driss.security.Fingerprint

abstract class ConnectionEditActivity : DrissActivity() {

    private lateinit var mNameEditText: EditText
    private lateinit var mPairingText: TextView
    private lateinit var mEncryptionText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // the subclass sets its content before calling this
        keepContentClearOfSystemBars()

        supportActionBar?.setDisplayHomeAsUpEnabled(true) // show back button

        findViewById<Button>(R.id.save).setOnClickListener { finish() }

        mNameEditText = findViewById(R.id.name)
        mPairingText = findViewById(R.id.pairing_state)
        mEncryptionText = findViewById(R.id.encryption)
    }

    override fun onResume() {
        super.onResume()

        mNameEditText.setText(connPref.name)
        // the key's first digits, to compare with the computer's if in doubt
        mPairingText.text = connPref.serverKey?.let { getString(R.string.text_pairing_state_paired, Fingerprint.short(it)) }
            ?: getString(R.string.text_pairing_state_unpaired)
        mEncryptionText.text = connPref.tlsVersion?.replace("TLSv", "TLS ") ?: getString(R.string.text_encryption_unknown)
    }

    override fun onPause() {
        super.onPause()

        connPref.name = mNameEditText.text.toString()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
        }
        return true
    }

    companion object {
        /** The connection being edited, set by the list before it opens this screen. */
        lateinit var connPref: ConnectPref
    }
}
