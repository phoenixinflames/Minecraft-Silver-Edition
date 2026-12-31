# Developer self-test / benchmark. Usage: powershell -File tools\bench.ps1 [-Seconds 60] [-Rd 0] [-Jfr name] [-E4mc] [-Extra "-D..."]
# The game window is minimised without taking keyboard focus, so it does not get in the way
# (-Visible leaves it on screen: minimised reads about 17% too many FPS).
param([int]$Seconds = 60, [int]$Rd = 0, [string]$Jfr = "", [switch]$E4mc, [switch]$Visible, [switch]$NoBuild, [string]$Extra = "")
$root = Split-Path -Parent $PSScriptRoot
# two at once would save each other's test settings over the player's own
$lock = "$root\run\bench.lock"
if ((Test-Path $lock) -and (Get-Process -Id (Get-Content $lock) -ErrorAction SilentlyContinue)) { Write-Host "another bench is running"; exit 1 }
Set-Content $lock $PID
if (-not $NoBuild) { & "$root\build.bat" | Out-Host; if ($LASTEXITCODE -ne 0) { Remove-Item $lock; exit 1 } }
$opts = "-Dmcplus.bench=$PID -Dmcplus.autotest=1 -Dmcplus.autotest.seconds=$Seconds -Dmcplus.autotest.rd=$Rd"
if ($E4mc) { $opts += " -Dmcplus.autotest.e4mc=1" }
if ($Extra) { $opts += " $Extra" }
if ($Jfr) { $opts += " -XX:+IgnoreUnrecognizedVMOptions -XX:+UnlockCommercialFeatures -XX:+FlightRecorder -XX:FlightRecorderOptions=stackdepth=512 -XX:StartFlightRecording=settings=profile,filename=$Jfr.jfr,dumponexit=true" }
$env:MCPLUS_JVM = $opts
Remove-Item "$root\run\autotest-result.txt" -ErrorAction SilentlyContinue

$winlog = "$root\run\window.log"
Remove-Item $winlog -ErrorAction SilentlyContinue
# Watcher: as soon as the game window appears, minimise it without activating it (SW_SHOWMINNOACTIVE).
$watcher = Start-Job -ArgumentList $winlog, $Visible.IsPresent, $PID -ScriptBlock {
    param($log, $visible, $id)
    Add-Type -Namespace W -Name U -MemberDefinition '[DllImport("user32.dll")] public static extern bool ShowWindow(System.IntPtr h, int c); [DllImport("user32.dll")] public static extern bool IsIconic(System.IntPtr h); [DllImport("user32.dll")] public static extern int GetWindowLong(System.IntPtr h, int i); [DllImport("user32.dll")] public static extern bool GetWindowPlacement(System.IntPtr h, int[] p);'
    $last = ""
    $until = (Get-Date).AddMinutes(15)
    $seen = $false
    while ((Get-Date) -lt $until) {
        $p = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like "*mcplus.bench=$id *" } | Select-Object -First 1
        if ($p) {
            $seen = $true
            $h = (Get-Process -Id $p.ProcessId -ErrorAction SilentlyContinue).MainWindowHandle
            if ($h -and $h -ne 0) {
                # log window style and restored rectangle when they change (lets tests check borderless while minimised)
                $pl = New-Object int[] 11; $pl[0] = 44; [W.U]::GetWindowPlacement($h, $pl) | Out-Null
                $st = [W.U]::GetWindowLong($h, -16)
                $line = "style=0x{0:X8} caption={1} thickframe={2} rect={3},{4},{5},{6}" -f $st, (($st -band 0xC00000) -eq 0xC00000), (($st -band 0x40000) -ne 0), $pl[7], $pl[8], $pl[9], $pl[10]
                if ($line -ne $last) { Add-Content $log ("{0} {1}" -f [DateTimeOffset]::Now.ToUnixTimeMilliseconds(), $line); $last = $line }
                if (-not $visible -and -not [W.U]::IsIconic($h)) { [W.U]::ShowWindow($h, 7) | Out-Null }
            }
        } elseif ($seen) { break }
        Start-Sleep -Milliseconds 100
    }
}
# tests change settings: keep the player's own video settings safe
$optf = "$root\run\optionsplus.txt"
if ((Test-Path $optf) -and -not (Test-Path "$optf.bench-bak")) { Copy-Item $optf "$optf.bench-bak" } # one left by a stopped run holds the real ones
$vopt = "$root\run\options.txt"  # the game's own options: self-tests change render distance, particles...
if ((Test-Path $vopt) -and -not (Test-Path "$vopt.bench-bak")) { Copy-Item $vopt "$vopt.bench-bak" }
$sopt = "$root\run\shaderpacks\Silver Shaders.txt" # the shader tests write their own
if ((Test-Path $sopt) -and -not (Test-Path "$sopt.bench-bak")) { Copy-Item $sopt "$sopt.bench-bak" }
cmd /c "`"$root\run.bat`" Tester > `"$root\run\launch.log`" 2>&1"
if (Test-Path "$optf.bench-bak") { Move-Item "$optf.bench-bak" $optf -Force }
if (Test-Path "$vopt.bench-bak") { Move-Item "$vopt.bench-bak" $vopt -Force }
if (Test-Path "$sopt.bench-bak") { Move-Item "$sopt.bench-bak" $sopt -Force }
Stop-Job $watcher -ErrorAction SilentlyContinue; Receive-Job $watcher -ErrorAction SilentlyContinue | Out-Null; Remove-Job $watcher -Force -ErrorAction SilentlyContinue
Remove-Item $lock -ErrorAction SilentlyContinue
Get-Content "$root\run\autotest-result.txt"
