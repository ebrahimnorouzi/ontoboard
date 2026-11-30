<#
    The board and the dialogs as Linux draws them, in one command, and the proof that they were
    (B4, 1.156.0).

    GitHub's Linux runner draws Swing's Metal look in DejaVu Sans, wider than Windows' Arial - and
    the board in DejaVu Sans too, as its family is the first installed of Segoe UI, Inter,
    Helvetica Neue, Roboto, DejaVu Sans... (SchemaStyles), which is Segoe UI here. 1.155.0's pull
    request failed on Linux only, a line through an arrowhead, although every run here was green:
    the dialogs had been run in DejaVu Sans, the board never.

    This runs the board's tests (the canvas and layout packages) and the dialogs' tests with the
    board's family and Metal's four fonts set to DejaVu Sans, as on the runner. It then reads
    surefire's own reports, to show the properties reached every forked JVM with the values meant:
    a check that would pass with the font silently ignored is no check.

    Usage (Windows PowerShell 5.1, from anywhere):
        powershell -NoProfile -File protege-plugin\tools\release-checks.ps1

    DejaVu Sans has to be installed (DejaVuSans.ttf in the Windows or the user's fonts): without it
    the board keeps its own font, whatever the property says, and this stops rather than pass.

    Exit codes
        0  every test green, and the fonts took
        1  a test failed, or a font did not take
        2  could not run (no DejaVu Sans, no Maven)
#>
$ErrorActionPreference = 'Stop'
$plugin = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $plugin

$installed = @("$env:WINDIR\Fonts\DejaVuSans.ttf",
    "$env:LOCALAPPDATA\Microsoft\Windows\Fonts\DejaVuSans.ttf") |
    Where-Object { Test-Path -LiteralPath $_ }
if (-not $installed) {
    Write-Host ('release-checks: DejaVu Sans is not installed (DejaVuSans.ttf) - the board would ' +
        'keep its own font, so nothing here would be drawn as Linux draws it.') -ForegroundColor Red
    exit 2
}

# What GitHub's Linux runner has, as the forked test JVMs are to have it.
$expected = [ordered]@{
    'ontoboard.boardFont'           = 'DejaVu Sans'
    'swing.plaf.metal.controlFont'  = 'DejaVu Sans-BOLD-12'
    'swing.plaf.metal.userFont'     = 'DejaVu Sans-PLAIN-12'
    'swing.plaf.metal.systemFont'   = 'DejaVu Sans-PLAIN-12'
    'swing.plaf.metal.smallFont'    = 'DejaVu Sans-PLAIN-10'
}

# Through cmd, as only that quoting gets a family with a blank to the forked JVM (a .cmd file's \"
# does not). cmd is handed this one argument as it is written here - "" is a quotation mark inside
# it - and Java's own reading of its command line turns it into one -DargLine with the family in
# quotes, which surefire then splits as a shell would. In a single-quoted PowerShell string only ''
# is special: it is one '.
$argLine = '"-DargLine=-Dontoboard.boardFont=""DejaVu Sans""' +
    ' -Dswing.plaf.metal.controlFont=''DejaVu Sans-BOLD-12''' +
    ' -Dswing.plaf.metal.userFont=''DejaVu Sans-PLAIN-12''' +
    ' -Dswing.plaf.metal.systemFont=''DejaVu Sans-PLAIN-12''' +
    ' -Dswing.plaf.metal.smallFont=''DejaVu Sans-PLAIN-10''"'

$runs = @(
    @{ Name = 'the board, as Linux draws it'; Clean = $true
       Tests = 'de/fizkarlsruhe/ise/ontoboard/canvas/**/*Test.java,de/fizkarlsruhe/ise/ontoboard/layout/**/*Test.java' },
    @{ Name = 'the dialogs, as Linux draws them'; Clean = $false
       Tests = '*Dialog*Test,*Panel*Test,*Form*Test,*Chooser*Test,*Wizard*Test,ProjectConfigHelpTest,ProjectCreatedMessageTest,RangeChoiceTest,SchemaCanvasViewTest,SheetGridWidthTest,ChooseTargetTest' }
)

$reports = Join-Path $plugin 'target\surefire-reports'
$failed = $false
$index = 0
foreach ($run in $runs) {
    $index++
    Write-Host ''
    Write-Host "== $($run.Name)"
    $goals = if ($run.Clean) { 'clean test' } else { 'test' }
    $line = "mvn -o -B $goals ""-Dtest=$($run.Tests)"" -Dsurefire.failIfNoSpecifiedTests=false $argLine"
    # Not under target: the first run's clean removes that folder while the log is open.
    $log = Join-Path $env:TEMP "ontoboard-release-checks-$index.log"
    & cmd /c "$line > ""$log"" 2>&1"
    $status = $LASTEXITCODE

    $files = @(Get-ChildItem -LiteralPath $reports -Filter 'TEST-*.xml' -ErrorAction SilentlyContinue)
    if ($files.Count -eq 0) {
        Write-Host "  no surefire report was written - see $log" -ForegroundColor Red
        $failed = $true
        continue
    }
    $tests = 0; $failures = 0; $errors = 0; $skipped = 0
    $wrong = @()
    foreach ($file in $files) {
        [xml]$report = Get-Content -LiteralPath $file.FullName -Raw -Encoding UTF8
        $suite = $report.testsuite
        $tests += [int]$suite.tests; $failures += [int]$suite.failures
        $errors += [int]$suite.errors; $skipped += [int]$suite.skipped
        $properties = @{}
        foreach ($property in $suite.properties.property) { $properties[$property.name] = $property.value }
        foreach ($name in $expected.Keys) {
            if ($properties[$name] -ne $expected[$name]) {
                $wrong += "$($file.Name): $name is '$($properties[$name])', not '$($expected[$name])'"
            }
        }
    }
    Write-Host ("  $($files.Count) classes: $tests tests, $failures failures, $errors errors, " +
        "$skipped skipped (maven exit $status; log $log)")
    if ($status -ne 0 -or $failures -gt 0 -or $errors -gt 0) { $failed = $true }
    if ($wrong.Count -gt 0) {
        Write-Host '  the fonts did not take:' -ForegroundColor Red
        $wrong | Select-Object -First 10 | ForEach-Object { Write-Host "    $_" -ForegroundColor Red }
        $failed = $true
    } else {
        Write-Host "  boardFont took: $($expected['ontoboard.boardFont']), and Metal's four fonts too, in every report"
    }
    # The next run's reports are its own.
    Rename-Item -LiteralPath $reports -NewName "surefire-reports-release-checks-$index"
}

Write-Host ''
if ($failed) {
    Write-Host 'release-checks: FAILED' -ForegroundColor Red
    exit 1
}
Write-Host 'release-checks: PASSED - the board and the dialogs, drawn in DejaVu Sans as on Linux' -ForegroundColor Green
exit 0
