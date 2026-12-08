; SPDX-FileCopyrightText: 2026 ybblab
; SPDX-License-Identifier: Apache-2.0

Unicode true
ManifestSupportedOS all
RequestExecutionLevel user
SetCompressor /SOLID lzma

!include MUI2.nsh
!include FileFunc.nsh
!include WinVer.nsh
!include x64.nsh

!define UNINSTALL_KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\com.ybblab.ddremote.controller"
!define PREVIOUS "$INSTDIR.ddremote-previous"

Var InstallParent
Var StagedDir

Name "$(ProductName)"
OutFile "${OUTPUT}"
InstallDir "$LOCALAPPDATA\Programs\DD-Remote"
VIProductVersion "${PE_VERSION}.0"
VIAddVersionKey "ProductName" "DD-Remote"
VIAddVersionKey "FileDescription" "DD-Remote Setup"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "LegalCopyright" "Copyright 2026 ybblab"

!define MUI_ICON "AppIcon.ico"
!define MUI_UNICON "AppIcon.ico"
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
!insertmacro MUI_LANGUAGE "SimpChinese"

LangString ProductName ${LANG_ENGLISH} "DD-Remote"
LangString ProductName ${LANG_SIMPCHINESE} "DD远程"
LangString UnsupportedWindows ${LANG_ENGLISH} "This installer requires an x64 PC with Windows 10 (1809 or later) or Windows 11, or an ARM PC with Windows 11."
LangString UnsupportedWindows ${LANG_SIMPCHINESE} "此安装包适用于运行 Windows 10（1809 或更高版本）或 Windows 11 的 x64 电脑，以及运行 Windows 11 的 ARM 电脑。"
LangString CloseApp ${LANG_ENGLISH} "Close DD-Remote and any other DD-Remote installer or uninstaller, then click Retry."
LangString CloseApp ${LANG_SIMPCHINESE} "请退出 DD远程并关闭其他 DD远程 安装或卸载窗口，再点「重试」。"
LangString ReplaceBlocked ${LANG_ENGLISH} "Windows could not replace the application files. Close DD-Remote and click Retry. If the error persists, run the installer from Downloads and check that your account can write to the installation folder."
LangString ReplaceBlocked ${LANG_SIMPCHINESE} "Windows 无法替换程序文件。请退出 DD远程后点「重试」。若仍失败，请从「下载」文件夹运行安装包，并确认当前帐户可以写入安装文件夹。"
LangString StageFailed ${LANG_ENGLISH} "Setup could not prepare the new application files. Check the free space and write permissions in the installation folder, then try again."
LangString StageFailed ${LANG_SIMPCHINESE} "无法准备新版程序文件。请检查安装文件夹所在磁盘的剩余空间和写入权限，再运行安装包。"
LangString RestoreFailed ${LANG_ENGLISH} "Windows could not restore the previous installation. Its files are still in $\"${PREVIOUS}$\". Close DD-Remote and run this installer again from Downloads."
LangString RestoreFailed ${LANG_SIMPCHINESE} "Windows 无法恢复旧版。旧版文件仍保存在 $\"${PREVIOUS}$\"。请退出 DD远程，再从「下载」文件夹运行安装包。"

!ifdef SIGN_INSTALLER
  !uninstfinalize '"${__FILEDIR__}/../../scripts/sign-windows.sh" "%1"' = 0
  !finalize '"${__FILEDIR__}/../../scripts/sign-windows.sh" "%1"' = 0
!endif

Function .onInit
  ${If} ${IsNativeAMD64}
  ${AndIf} ${AtLeastBuild} 17763
    Return
  ${EndIf}
  ${If} ${IsNativeARM64}
  ${AndIf} ${AtLeastWin11}
    Return
  ${EndIf}
  MessageBox MB_OK|MB_ICONSTOP "$(UnsupportedWindows)" /SD IDOK
  SetErrorLevel 1
  Abort
FunctionEnd

; Share the window's mutex so the app and installer cannot run at the same time.
; Windows releases the handle when the installer or uninstaller exits.
!macro RequireClosedApp
  ${Do}
    System::Call 'kernel32::CreateMutexW(p 0, i 0, w "Local\DDRemote.Controller") p .r0 ?e'
    Pop $1
    ${If} $0 != 0
      ${If} $1 != 183 ; ERROR_ALREADY_EXISTS
        ${ExitDo}
      ${EndIf}
      System::Call 'kernel32::CloseHandle(p r0)'
    ${EndIf}
    MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "$(CloseApp)" /SD IDCANCEL IDRETRY +3
    SetErrorLevel 1
    Abort
  ${Loop}
!macroend

; Test for existing handles that deny delete/rename access before moving the old installation.
!macro CheckReplaceable path onError
  ${If} ${FileExists} "${path}"
    ; DELETE, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE, OPEN_EXISTING.
    System::Call 'kernel32::CreateFileW(w "${path}", i 0x10000, i 7, p 0, i 3, i 0, p 0) p .r8'
    IntPtrCmp $8 -1 ${onError}
    System::Call 'kernel32::CloseHandle(p r8)'
  ${EndIf}
!macroend

!macro RemoveProgramFiles path
  Delete "${path}\DD-Remote.exe"
  Delete "${path}\ddremote-core.exe"
  Delete "${path}\Uninstall.exe"
  RMDir /r "${path}\licenses"
  RMDir "${path}"
!macroend

Section
  !insertmacro RequireClosedApp
  SetShellVarContext current
  ${GetParent} "$INSTDIR" $InstallParent
  ClearErrors
  SetOutPath "$InstallParent"
  IfErrors stage_failed

  retry:
  ; Recover the previous copy if an earlier install ended between the directory moves.
  ${If} ${FileExists} "${PREVIOUS}\."
    ${If} ${FileExists} "$INSTDIR\."
      !insertmacro RemoveProgramFiles "${PREVIOUS}"
      IfFileExists "${PREVIOUS}\." replace_blocked
    ${Else}
      ClearErrors
      Rename "${PREVIOUS}" "$INSTDIR"
      IfErrors restore_failed
    ${EndIf}
  ${EndIf}
  !insertmacro CheckReplaceable "$INSTDIR\DD-Remote.exe" replace_blocked
  !insertmacro CheckReplaceable "$INSTDIR\ddremote-core.exe" replace_blocked

  ; Extract on the same volume so both programs and the uninstaller can be switched together.
  ${If} $StagedDir == ""
    ClearErrors
    GetTempFileName $StagedDir "$InstallParent"
    IfErrors stage_failed
    Delete "$StagedDir"
    IfErrors stage_failed
    SetOverwrite try
    SetOutPath "$StagedDir"
    IfErrors stage_failed
    File "${PAYLOAD}/DD-Remote.exe"
    File "${PAYLOAD}/ddremote-core.exe"
    IfErrors stage_failed
    SetOutPath "$StagedDir\licenses"
    IfErrors stage_failed
    File "${PAYLOAD}/licenses/*"
    File "../../LICENSES/NSIS-Zlib.txt"
    IfErrors stage_failed
    WriteUninstaller "$StagedDir\Uninstall.exe"
    IfErrors stage_failed
    SetOutPath "$InstallParent"
    IfErrors stage_failed
  ${EndIf}

  ClearErrors
  ${If} ${FileExists} "$INSTDIR\."
    Rename "$INSTDIR" "${PREVIOUS}"
    IfErrors replace_blocked
  ${EndIf}
  Rename "$StagedDir" "$INSTDIR"
  IfErrors rollback
  StrCpy $StagedDir ""
  ${If} ${FileExists} "${PREVIOUS}\."
    !insertmacro RemoveProgramFiles "${PREVIOUS}"
  ${EndIf}

  SetOutPath "$INSTDIR"
  CreateShortCut "$SMPROGRAMS\DD-Remote.lnk" "$INSTDIR\DD-Remote.exe"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayName" "$(ProductName)"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "Publisher" "ybblab"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayIcon" "$INSTDIR\DD-Remote.exe"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" "NoModify" 1
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" "NoRepair" 1
  Goto done

  rollback:
  ${If} ${FileExists} "${PREVIOUS}\."
    ClearErrors
    Rename "${PREVIOUS}" "$INSTDIR"
    IfErrors restore_failed
  ${EndIf}
  replace_blocked:
  MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "$(ReplaceBlocked)" /SD IDCANCEL IDRETRY retry
  Goto cancelled

  stage_failed:
  MessageBox MB_OK|MB_ICONSTOP "$(StageFailed)" /SD IDOK
  Goto cancelled

  restore_failed:
  MessageBox MB_OK|MB_ICONSTOP "$(RestoreFailed)" /SD IDOK

  cancelled:
  SetOutPath "$InstallParent"
  ${If} $StagedDir != ""
    RMDir /r "$StagedDir"
    Delete "$StagedDir"
  ${EndIf}
  SetErrorLevel 1
  Abort

  done:
SectionEnd

Section "Uninstall"
  !insertmacro RequireClosedApp
  SetShellVarContext current
  Delete "$INSTDIR\DD-Remote.exe"
  Delete "$INSTDIR\ddremote-core.exe"
  RMDir /r "$INSTDIR\licenses"
  Delete "$SMPROGRAMS\DD-Remote.lnk"
  DeleteRegKey HKCU "${UNINSTALL_KEY}"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
SectionEnd
