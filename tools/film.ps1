# The short film in the background: two cores, lowest priority, hidden window. .\tools\film.ps1 '-Pdraft=true' '-Ptake=03,08'
param([Parameter(ValueFromRemainingArguments = $true)]$rest)
$me = Get-Process -Id $PID
$me.PriorityClass = 'Idle'
$me.ProcessorAffinity = [IntPtr]([long]3 -shl ([Environment]::ProcessorCount - 2))
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "$env:APPDATA\.minecraft\runtime\java-runtime-epsilon\windows\java-runtime-epsilon" }
Set-Location "$PSScriptRoot\.."
& .\gradlew.bat --no-daemon --max-workers=2 --console=plain runClientGameTest '-Pscene=showcase-film' @rest
