; Un seul fichier pour tous les Windows : choisit l'installateur du processeur et le lance.
Unicode true
!include LogicLib.nsh
!include x64.nsh
!include FileFunc.nsh
Name "Open Flow"
OutFile "${OUT}"
Icon "src-tauri/icons/icon.ico"
RequestExecutionLevel user
SilentInstall silent
SetCompressor /SOLID lzma
Section
  InitPluginsDir
  SetOutPath $PLUGINSDIR
  ${If} ${IsNativeARM64}
    File /oname=setup.exe "${ARM64}"
  ${ElseIf} ${RunningX64}
    File /oname=setup.exe "${X64}"
  ${Else}
    File /oname=setup.exe "${X86}"
  ${EndIf}
  ${GetParameters} $R0
  ExecWait '"$PLUGINSDIR\setup.exe" $R0' $0
  SetErrorLevel $0
SectionEnd
