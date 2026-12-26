package boolgasoft.driss.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What decides how DRISS starts: the scheduled task (Windows), the start with the session (Linux). */
class StartTest {

    private val mProgram = "C:\\Program Files\\DRISS\\DRISS.exe"

    private fun task(level: String = "HighestAvailable", settings: String = "", trigger: String = "true",
                     command: String = "\"$mProgram\"") = """
        <Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
          <Triggers><LogonTrigger><Enabled>$trigger</Enabled></LogonTrigger></Triggers>
          <Principals><Principal id="Author"><RunLevel>$level</RunLevel></Principal></Principals>
          <Settings><MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>$settings</Settings>
          <Actions Context="Author"><Exec><Command>$command</Command><Arguments>--hidden</Arguments></Exec></Actions>
        </Task>"""

    @Test
    fun theTaskOfTheInstallerIsUsed() {
        assertTrue(ScheduledStart.isElevatedStartOf(task(), mProgram))
        assertTrue(ScheduledStart.isElevatedStartOf(task(settings = "<Enabled>true</Enabled>"), mProgram.lowercase()))
        // not at logon any more, but still there to be run
        assertTrue(ScheduledStart.isElevatedStartOf(task(trigger = "false"), mProgram))
    }

    @Test
    fun anotherTaskIsNot() {
        assertFalse(ScheduledStart.isElevatedStartOf(task(settings = "<Enabled>false</Enabled>"), mProgram))
        assertFalse(ScheduledStart.isElevatedStartOf(task(level = "LeastPrivilege"), mProgram))
        assertFalse(ScheduledStart.isElevatedStartOf(task(command = "C:\\other\\DRISS.exe"), mProgram))
        assertFalse(ScheduledStart.isElevatedStartOf("", mProgram))
    }

    @Test
    fun aMissingOrDisabledTaskIsLogged() {
        assertNull(ScheduledStart.missing("DRISS", task(trigger = "false"), "x"))
        assertTrue(ScheduledStart.missing("DRISS", null, "x")!!.startsWith("scheduled task \"DRISS\" not found: x"))
        assertTrue(ScheduledStart.missing("DRISS", task(settings = "<Enabled>false</Enabled>"), "x")!!.contains("disabled"))
    }

    @Test
    fun theStartWithTheSessionBecomesHiddenOnce() {
        val lOld = "[Desktop Entry]\nExec=/opt/driss/start.sh\nTerminal=false\n"
        val lNew = "[Desktop Entry]\nExec=/opt/driss/start.sh --hidden\nTerminal=false\n"
        assertEquals(lNew, LinuxSetup.withHidden(lOld))
        assertEquals(lNew, LinuxSetup.withHidden(lNew))
        val lOther = "[Desktop Entry]\nExec=/usr/bin/java -jar /home/me/driss/driss.jar\n"
        assertEquals(lOther, LinuxSetup.withHidden(lOther))
    }
}
