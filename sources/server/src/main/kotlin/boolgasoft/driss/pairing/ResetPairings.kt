package boolgasoft.driss.pairing

import java.io.File

/**
 * `--reset-pairings`: forgets every paired phone, when none is left to open pairing (lost,
 * reset). Pairing opens again for the first phone that connects. The computer's key stays: a
 * phone that kept it is simply paired again. In a terminal, or through ssh: it needs no display.
 */
object ResetPairings {

    /** The exit code: 0 done, 1 not done. */
    @JvmStatic
    fun run(): Int {
        val lFolder = MachineIdentity.defaultFolder()
        val lList = PhoneList(File(lFolder, PhoneList.FILE))
        return try {
            val lCount = lList.all().size
            lList.clear()
            println("DRISS: $lCount paired device(s) forgotten, in $lFolder.")
            println("The first device that connects now pairs with the code shown on this computer.")
            println("If pairing was closed after wrong codes, restart the server.")
            0
        } catch (e: Exception) {
            println("DRISS: the paired devices could not be forgotten, in $lFolder: $e")
            println("Run it again as an administrator (Windows) or with sudo (Linux).")
            1
        }
    }
}
