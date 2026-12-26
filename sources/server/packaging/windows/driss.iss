; The Windows installer of the DRISS server (Inno Setup 6), built by the Gradle task
; :server:windowsInstaller, which gives the defines below. It installs the program made by
; jpackage (DRISS.exe, app\, runtime\) in Program Files, and:
;  - allows DRISS.exe, and only it, through Windows Defender Firewall, on private and domain
;    networks: no question at the first connection, and no rule for every Java program;
;  - creates the scheduled task "DRISS", which starts the server with the user's rights or as
;    administrator, as chosen (only a task starts a program elevated without a UAC prompt), at
;    logon if asked, without its window (--hidden); it is also how this installer starts the
;    server again, then shows its window (--show), and how DRISS.exe started by hand gets the
;    administrator's rights (ScheduledStart.kt);
;  - installs over an earlier version, closing the server first and starting it again before
;    the last page, never asking anything: DRISS may be the only keyboard and mouse of the
;    computer, and closing it would leave nobody to click;
;  - creates the scheduled task "DRISS update", which installs an update of the server without
;    a UAC prompt (DRISS.exe --update, see Updater.kt): it starts this installer with
;    /VERYSILENT /UPDATE=1.
;
; Program Files only, no choice of folder: only an administrator can change what is there,
; which matters as soon as the server runs as administrator.

#ifndef AppVersion
  #error AppVersion is given by Gradle (/DAppVersion=…)
#endif
; The four numbers, protocols included, for the file's properties only
#ifndef FullVersion
  #error FullVersion is given by Gradle (/DFullVersion=…)
#endif

; Created by the server and by DRISS.exe --update: same names in InstallerSignals.kt
#define AppMutexName "boolgasoft.driss.server,Global\boolgasoft.driss.server"
#define UpdaterMutexName "boolgasoft.driss.updater,Global\boolgasoft.driss.updater"
#define QuitEventName "boolgasoft.driss.server.quit"
#define TaskName "DRISS"
#define UpdateTaskName "DRISS update"
#define FirewallRule "DRISS"

[Setup]
AppId={{8491847F-EFE4-41C5-A78A-88DF6401A594}
AppName=DRISS
AppVersion={#AppVersion}
AppVerName=DRISS {#AppVersion}
AppPublisher=Boolgasoft
AppPublisherURL=https://github.com/boolgasoft/driss-remote-control-keyboard-mouse
AppSupportURL=https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/issues
AppUpdatesURL=https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases
VersionInfoVersion={#FullVersion}
DefaultDirName={autopf}\DRISS
DisableDirPage=yes
DisableProgramGroupPage=yes
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
OutputBaseFilename=DRISS-server-{#AppVersion}-setup-win64
SetupIconFile=driss.ico
UninstallDisplayIcon={app}\DRISS.exe
UninstallDisplayName=DRISS
WizardStyle=modern
; drawn from the icon's artwork, in three sizes: Setup takes the one nearest to the screen's scale
WizardImageFile=wizard-202.png,wizard-336.png,wizard-534.png
WizardSmallImageFile=wizard-small-58.png,wizard-small-97.png,wizard-small-159.png
; LZMA, not LZMA2, and each file compressed on its own: suspected of letting Defender read
; inside the installer, where one solid LZMA2 block looked like a hidden payload to its
; machine learning (Bearfoos!ml on the unsigned installer)
Compression=lzma/fast
SolidCompression=no
; the running server is closed by the [Code] below, not by the Restart Manager
CloseApplications=no
; the scheduled tasks are the installing user's own
UsedUserAreasWarning=no
ShowLanguageDialog=auto

[Languages]
Name: "en"; MessagesFile: "compiler:Default.isl"
Name: "fr"; MessagesFile: "compiler:Languages\French.isl"
Name: "ar"; MessagesFile: "compiler:Languages\Arabic.isl"

[CustomMessages]
; French is the reference: written first, English and Arabic made from it.
fr.GroupLogon=Au démarrage :
fr.TaskLogon=Lancer DRISS à l'ouverture de ma session
fr.TaskLogonNormal=avec mes droits habituels
fr.TaskLogonAdmin=en administrateur, pour atteindre aussi les fenêtres lancées en administrateur
en.GroupLogon=At startup:
en.TaskLogon=Start DRISS when I log in
en.TaskLogonNormal=with my usual rights
en.TaskLogonAdmin=as administrator, to reach windows run as administrator too
ar.GroupLogon=عند بدء التشغيل:
ar.TaskLogon=تشغيل DRISS عند تسجيل دخولي
ar.TaskLogonNormal=بصلاحياتي المعتادة
ar.TaskLogonAdmin=كمسؤول، للوصول أيضًا إلى النوافذ التي تعمل كمسؤول

[Tasks]
Name: "logon"; Description: "{cm:TaskLogon}"; GroupDescription: "{cm:GroupLogon}"
Name: "logon\normal"; Description: "{cm:TaskLogonNormal}"; Flags: exclusive
Name: "logon\admin"; Description: "{cm:TaskLogonAdmin}"; Flags: exclusive unchecked

[Dirs]
; the computer's key and the paired phones, common to every account: the server of each account
; reads the key and updates the list. Removed at uninstall, like everything DRISS added
Name: "{commonappdata}\DRISS"; Permissions: users-modify

[InstallDelete]
; a server installed by hand before the installer: driss.jar and lib\, run by a Java of the system
Type: files; Name: "{app}\driss.jar"
Type: filesandordirs; Name: "{app}\lib"
; the earlier version, whole: no library of an older version left behind
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
; the Startup shortcut of earlier versions of this installer: the task "DRISS" does it now
Type: files; Name: "{userstartup}\DRISS.lnk"

[Files]
Source: "{#AppImage}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "{#LicenseFile}"; DestDir: "{app}"; DestName: "LICENSE.txt"; Flags: ignoreversion
Source: "{#NoticeFile}"; DestDir: "{app}"; DestName: "NOTICE.txt"; Flags: ignoreversion
Source: "{#ThirdPartyFile}"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\DRISS"; Filename: "{app}\DRISS.exe"

[UninstallDelete]
; the installers DRISS.exe --update copied there, and its logs
Type: filesandordirs; Name: "{app}\update"
; the computer's key and the paired phones
Type: filesandordirs; Name: "{commonappdata}\DRISS"

[Code]
const
  WaitStep = 500;          { ms }
  UpdaterWaitSteps = 60;   { DRISS.exe --update ends right after starting this installer }
  ServerWaitSteps = 30;    { the server quits when asked, as by its own "Quit" }
  KillWaitSteps = 10;
  EVENT_MODIFY_STATE = 2;

function OpenEvent(DesiredAccess: Cardinal; InheritHandle: Integer; Name: String): THandle;
  external 'OpenEventW@kernel32.dll stdcall';
function SetEvent(Event: THandle): Integer;
  external 'SetEvent@kernel32.dll stdcall';
function CloseHandle(Handle: THandle): Integer;
  external 'CloseHandle@kernel32.dll stdcall';

{ Waits while one of Mutexes exists, Steps times at most. True when none is left. }
function WaitForMutexes(const Mutexes: String; Steps: Integer): Boolean;
var
  Step: Integer;
begin
  Step := 0;
  while CheckForMutexes(Mutexes) and (Step < Steps) do begin
    Sleep(WaitStep);
    Step := Step + 1;
  end;
  Result := not CheckForMutexes(Mutexes);
end;

{ Sets the event that makes the server quit, in this session (local name) or another (Global). }
procedure AskToQuit(const Name: String);
var
  Event: THandle;
begin
  Event := OpenEvent(EVENT_MODIFY_STATE, 0, Name);
  if Event <> 0 then begin
    SetEvent(Event);
    CloseHandle(Event);
    Log('server asked to quit: ' + Name);
  end;
end;

{ Runs a program of the system, hidden, and waits for it. True when it ended with code 0. }
function RunHiddenOk(const FileName, Parameters: String): Boolean;
var
  Code: Integer;
begin
  Result := False;
  if not Exec(ExpandConstant('{sys}\') + FileName, Parameters, '', SW_HIDE, ewWaitUntilTerminated, Code) then
    Log(FileName + ' not started: ' + SysErrorMessage(Code))
  else begin
    Log(FileName + ' ' + Parameters + ': ' + IntToStr(Code));
    Result := (Code = 0);
  end;
end;

procedure RunHidden(const FileName, Parameters: String);
begin
  RunHiddenOk(FileName, Parameters);
end;

{ Closes the running server without asking anything, after DRISS.exe --update has ended: the
  files they run from are replaced. As a last resort, DRISS.exe is killed. }
procedure CloseServer();
begin
  if not WaitForMutexes('{#UpdaterMutexName}', UpdaterWaitSteps) then
    Log('DRISS.exe --update still runs');
  if CheckForMutexes('{#AppMutexName}') then begin
    AskToQuit('{#QuitEventName}');
    AskToQuit('Global\{#QuitEventName}');
    if not WaitForMutexes('{#AppMutexName}', ServerWaitSteps) then begin
      Log('the server did not quit: killed');
      RunHidden('taskkill.exe', '/F /IM DRISS.exe');
      WaitForMutexes('{#AppMutexName}', KillWaitSteps);
    end;
  end;
  { jpackage's launcher: a parent DRISS.exe waits for the one that runs Java, and ends just after }
  Sleep(1000);
end;

{ Starts the server by its task "DRISS", at the level of rights chosen, whatever the rights of
  this installer (elevated, and from the start after an update by DRISS.exe --update). Before
  the last page, so that DRISS is there again to click "Finish". Without the task (not
  created), with the rights of the user who started this installer. }
procedure StartServer();
var
  Code: Integer;
begin
  if RunHiddenOk('schtasks.exe', '/Run /TN "{#TaskName}"') then begin
    { the task starts it hidden, as at logon: here somebody waits for it }
    if not ExecAsOriginalUser(ExpandConstant('{app}\DRISS.exe'), '--show', '', SW_SHOWNORMAL, ewNoWait, Code) then
      Log('window not shown: ' + SysErrorMessage(Code));
    Exit;
  end;
  if not ExecAsOriginalUser(ExpandConstant('{app}\DRISS.exe'), '', '', SW_SHOWNORMAL, ewNoWait, Code) then
    Log('server not started: ' + SysErrorMessage(Code));
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  CloseServer();
  Result := '';
end;

procedure DeleteFirewallRule();
begin
  RunHidden('netsh.exe', 'advfirewall firewall delete rule name="{#FirewallRule}"');
end;

{ DRISS.exe only, incoming, TCP, on private and domain networks. Any port: the user may change
  the server's in its window, and the server, without elevation, could not change the rule. }
procedure AddFirewallRule();
begin
  DeleteFirewallRule();
  RunHidden('netsh.exe', 'advfirewall firewall add rule name="{#FirewallRule}" dir=in action=allow'
    + ' program="' + ExpandConstant('{app}\DRISS.exe') + '" protocol=TCP profile=private,domain enable=yes'
    + ' description="DRISS server"');
end;

procedure DeleteScheduledTask(const Name: String);
begin
  RunHidden('schtasks.exe', '/Delete /TN "' + Name + '" /F');
end;

function XmlEscape(const Text: String): String;
begin
  Result := Text;
  StringChangeEx(Result, '&', '&amp;', True);
  StringChangeEx(Result, '<', '&lt;', True);
  StringChangeEx(Result, '>', '&gt;', True);
end;

{ A scheduled task of the installing user, with the highest rights (Elevated) or the usual ones:
  started at logon (Logon), and on demand, by the user (the server) or this installer, without
  a UAC prompt. Its XML goes to Task
  Scheduler's COM API as a string: schtasks' own options would leave "only on AC power" and a
  3-day limit, which would stop the server, and schtasks /XML only reads UTF-16 files, which
  this script does not write. The user and password given to RegisterTask stay empty (the
  principal comes from the XML): Pascal Script's Null makes the call fail. }
procedure CreateScheduledTask(const Name, Description, Arguments, TimeLimit: String; Logon, Elevated: Boolean);
var
  User, Xml, Triggers, RunLevel: String;
  Service, Folder: Variant;
begin
  User := XmlEscape(GetEnv('USERDOMAIN') + '\' + GetUserNameString());
  Triggers := '';
  if Logon then
    Triggers := '<Triggers><LogonTrigger><Enabled>true</Enabled><UserId>' + User + '</UserId></LogonTrigger></Triggers>';
  if Elevated then
    RunLevel := 'HighestAvailable'
  else
    RunLevel := 'LeastPrivilege';
  Xml := '<?xml version="1.0" encoding="UTF-16"?>' +
    '<Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">' +
    '<RegistrationInfo><Description>' + Description + '</Description></RegistrationInfo>' +
    Triggers +
    '<Principals><Principal id="Author"><UserId>' + User + '</UserId>' +
    '<LogonType>InteractiveToken</LogonType><RunLevel>' + RunLevel + '</RunLevel></Principal></Principals>' +
    '<Settings><MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>' +
    '<DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>' +
    '<StopIfGoingOnBatteries>false</StopIfGoingOnBatteries>' +
    '<ExecutionTimeLimit>' + TimeLimit + '</ExecutionTimeLimit></Settings>' +
    '<Actions Context="Author"><Exec><Command>"' + XmlEscape(ExpandConstant('{app}\DRISS.exe')) +
    '"</Command><Arguments>' + Arguments + '</Arguments></Exec></Actions></Task>';
  try
    Service := CreateOleObject('Schedule.Service');
    Service.Connect();
    Folder := Service.GetFolder('\');
    { 6: create or update; 3: interactive token }
    Folder.RegisterTask(Name, Xml, 6, '', '', 3, '');
    Log('scheduled task ' + Name + ' created for ' + User);
  except
    Log('scheduled task ' + Name + ' not created: ' + GetExceptionMessage());
  end;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssPostInstall then begin
    AddFirewallRule();
    { always there, to start the server at the level chosen; at logon only if asked }
    if WizardIsTaskSelected('logon\admin') then
      CreateScheduledTask('{#TaskName}', 'DRISS server, as administrator', '--hidden', 'PT0S',
        True, True)
    else
      CreateScheduledTask('{#TaskName}', 'DRISS server', '--hidden', 'PT0S',
        WizardIsTaskSelected('logon\normal'), False);
    CreateScheduledTask('{#UpdateTaskName}', 'DRISS: installs an update of the server, signed by its authors',
      '--update', 'PT10M', False, True);
    StartServer();
  end;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usUninstall then begin
    CloseServer();
    DeleteFirewallRule();
    DeleteScheduledTask('{#TaskName}');
    DeleteScheduledTask('{#UpdateTaskName}');
  end;
end;
