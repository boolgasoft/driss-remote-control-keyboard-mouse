; The Windows installer of the DRISS server (Inno Setup 6), built by the Gradle task
; :server:windowsInstaller, which gives the defines below. It installs the program made by
; jpackage (DRISS.exe, app\, runtime\) in Program Files, and:
;  - allows DRISS.exe, and only it, through Windows Defender Firewall, on private and domain
;    networks: no question at the first connection, and no rule for every Java program;
;  - starts it at logon if asked, with the user's rights (a shortcut in the Startup folder) or
;    as administrator (a scheduled task: Windows does not start a program that asks for
;    administrator rights at logon otherwise);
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
VersionInfoVersion={#AppVersion}
DefaultDirName={autopf}\DRISS
DisableDirPage=yes
DisableProgramGroupPage=yes
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
OutputBaseFilename=DRISS-setup-{#AppVersion}-windows-x64
SetupIconFile=driss.ico
UninstallDisplayIcon={app}\DRISS.exe
UninstallDisplayName=DRISS
WizardStyle=modern
; LZMA, not LZMA2, and each file compressed on its own: suspected of letting Defender read
; inside the installer, where one solid LZMA2 block looked like a hidden payload to its
; machine learning (Bearfoos!ml on the unsigned installer)
Compression=lzma/fast
SolidCompression=no
; the running server is closed by the [Code] below, not by the Restart Manager
CloseApplications=no
; the Startup shortcut and the scheduled task are the installing user's own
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

[InstallDelete]
; a server installed by hand before the installer: driss.jar and lib\, run by a Java of the system
Type: files; Name: "{app}\driss.jar"
Type: filesandordirs; Name: "{app}\lib"
; the earlier version, whole: no library of an older version left behind
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
; recreated below if still asked
Type: files; Name: "{userstartup}\DRISS.lnk"

[Files]
Source: "{#AppImage}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "{#LicenseFile}"; DestDir: "{app}"; DestName: "LICENSE.txt"; Flags: ignoreversion
Source: "{#NoticeFile}"; DestDir: "{app}"; DestName: "NOTICE.txt"; Flags: ignoreversion
Source: "{#ThirdPartyFile}"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\DRISS"; Filename: "{app}\DRISS.exe"
Name: "{userstartup}\DRISS"; Filename: "{app}\DRISS.exe"; Tasks: logon\normal

[UninstallDelete]
; the installers DRISS.exe --update copied there, and its logs
Type: filesandordirs; Name: "{app}\update"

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

{ Runs a program of the system, hidden, and waits for it. }
procedure RunHidden(const FileName, Parameters: String);
var
  Code: Integer;
begin
  if not Exec(ExpandConstant('{sys}\') + FileName, Parameters, '', SW_HIDE, ewWaitUntilTerminated, Code) then
    Log(FileName + ' not started: ' + SysErrorMessage(Code))
  else
    Log(FileName + ' ' + Parameters + ': ' + IntToStr(Code));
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

{ Starts the server: in the scheduled task when it runs as administrator, else with the rights
  of the user, not the administrator's ones of this installer. Before the last page, so that
  DRISS is there again to click "Finish". After an update by DRISS.exe --update, this installer
  runs elevated from the start, and so would "the original user": Explorer then starts the
  server, with the rights of the user's desktop. }
procedure StartServer();
var
  Code: Integer;
  Server: String;
begin
  Server := ExpandConstant('{app}\DRISS.exe');
  if WizardIsTaskSelected('logon\admin') then
    RunHidden('schtasks.exe', '/Run /TN "{#TaskName}"')
  else if ExpandConstant('{param:UPDATE|0}') = '1' then begin
    if not Exec(ExpandConstant('{win}\explorer.exe'), AddQuotes(Server), '', SW_SHOWNORMAL, ewNoWait, Code) then
      Log('server not started by Explorer: ' + SysErrorMessage(Code));
  end else if not ExecAsOriginalUser(Server, '', '', SW_SHOWNORMAL, ewNoWait, Code) then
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

{ DRISS.exe only, incoming, on private and domain networks. }
procedure AddFirewallRule();
begin
  DeleteFirewallRule();
  RunHidden('netsh.exe', 'advfirewall firewall add rule name="{#FirewallRule}" dir=in action=allow'
    + ' program="' + ExpandConstant('{app}\DRISS.exe') + '" profile=private,domain enable=yes'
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

{ A scheduled task of the installing user, with the highest rights: started at logon (Logon), or
  only on demand, by the user (the server) without a UAC prompt. Its XML goes to Task
  Scheduler's COM API as a string: schtasks' own options would leave "only on AC power" and a
  3-day limit, which would stop the server, and schtasks /XML only reads UTF-16 files, which
  this script does not write. The user and password given to RegisterTask stay empty (the
  principal comes from the XML): Pascal Script's Null makes the call fail. }
procedure CreateScheduledTask(const Name, Description, Arguments, TimeLimit: String; Logon: Boolean);
var
  User, Xml, Triggers: String;
  Service, Folder: Variant;
begin
  User := XmlEscape(GetEnv('USERDOMAIN') + '\' + GetUserNameString());
  Triggers := '';
  if Logon then
    Triggers := '<Triggers><LogonTrigger><Enabled>true</Enabled><UserId>' + User + '</UserId></LogonTrigger></Triggers>';
  Xml := '<?xml version="1.0" encoding="UTF-16"?>' +
    '<Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">' +
    '<RegistrationInfo><Description>' + Description + '</Description></RegistrationInfo>' +
    Triggers +
    '<Principals><Principal id="Author"><UserId>' + User + '</UserId>' +
    '<LogonType>InteractiveToken</LogonType><RunLevel>HighestAvailable</RunLevel></Principal></Principals>' +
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
    if WizardIsTaskSelected('logon\admin') then
      CreateScheduledTask('{#TaskName}', 'DRISS server, as administrator', '', 'PT0S', True)
    else
      DeleteScheduledTask('{#TaskName}');
    CreateScheduledTask('{#UpdateTaskName}', 'DRISS: installs an update of the server, signed by its authors',
      '--update', 'PT10M', False);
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
