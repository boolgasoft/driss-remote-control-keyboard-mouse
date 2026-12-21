package boolgasoft.driss.pairing

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The phones allowed to drive this computer, by their key's fingerprint: common to every account
 * of the computer (a phone paired in one session drives the others too; docs/security.md says
 * it). Read again at each use: another server (another account, the service before login), or
 * `--reset-pairings`, may have changed it.
 *
 * One line per phone, tab-separated: fingerprint, name, paired (ms since 1970), last connection.
 */
class PhoneList(private val file: File) {

    class Phone(val fingerprint: String, val name: String, val pairedAt: Long, val lastSeen: Long)

    @Synchronized
    fun all(): List<Phone> {
        if (!file.isFile) {
            return emptyList()
        }
        return file.readLines(Charsets.UTF_8).mapNotNull { lLine ->
            val lFields = lLine.split('\t')
            if (lFields.size < 4) {
                null
            } else {
                Phone(lFields[0], lFields[1], lFields[2].toLongOrNull() ?: 0, lFields[3].toLongOrNull() ?: 0)
            }
        }
    }

    fun isEmpty(): Boolean = all().isEmpty()

    fun find(fingerprint: String): Phone? = all().firstOrNull { it.fingerprint == fingerprint }

    /** Adds the phone, or renames it if already there. */
    @Synchronized
    fun add(fingerprint: String, name: String, now: Long = System.currentTimeMillis()) {
        write(all().filter { it.fingerprint != fingerprint } + Phone(fingerprint, name, now, now))
    }

    /** Notes the phone's connection, if it is in the list. */
    @Synchronized
    fun seen(fingerprint: String, now: Long = System.currentTimeMillis()) {
        val lPhones = all()
        if (lPhones.any { it.fingerprint == fingerprint }) {
            write(lPhones.map { if (it.fingerprint == fingerprint) Phone(it.fingerprint, it.name, it.pairedAt, now) else it })
        }
    }

    @Synchronized
    fun remove(fingerprint: String) {
        write(all().filter { it.fingerprint != fingerprint })
    }

    /** Forgets every phone: pairing opens again (`--reset-pairings`). */
    @Synchronized
    fun clear() {
        write(emptyList())
    }

    private fun write(phones: List<Phone>) {
        file.parentFile?.mkdirs()
        val lTemp = File(file.parentFile, file.name + ".tmp")
        lTemp.writeText(phones.joinToString("") { "${it.fingerprint}\t${it.name}\t${it.pairedAt}\t${it.lastSeen}\n" },
            Charsets.UTF_8)
        Files.move(lTemp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        const val FILE = "phones.txt"
    }
}
