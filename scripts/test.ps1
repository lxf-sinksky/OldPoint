param(
    [string]$Jdk,
    [string]$ZombieBuddy,
    [string]$Viewpoint,
    [string]$Game,
    [ValidateSet('All', 'Camera', 'Occlusion', 'Hooks', 'Reference')]
    [string[]]$Suite = @('Camera', 'Occlusion', 'Hooks')
)

$ErrorActionPreference = 'Stop'
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
. (Join-Path $PSScriptRoot 'environment.ps1')
$dependencies = Resolve-OldPointEnvironment -Jdk $Jdk -ZombieBuddy $ZombieBuddy -Viewpoint $Viewpoint -Game $Game
$Jdk = $dependencies.Jdk
$ZombieBuddy = $dependencies.ZombieBuddy
$Viewpoint = $dependencies.Viewpoint
$Game = $dependencies.Game
$selected = if ($Suite -contains 'All') { @('Camera', 'Occlusion', 'Hooks', 'Reference') } else { @($Suite | Select-Object -Unique) }
if ($selected | Where-Object { $_ -ne 'Hooks' }) {
    Get-Command python -ErrorAction Stop | Out-Null
}
& (Join-Path $PSScriptRoot 'build.ps1') @dependencies -SkipPackage
$java = Join-Path $Jdk 'bin\java.exe'
$javac = Join-Path $Jdk 'bin\javac.exe'
$jar = Join-Path $repo 'java\build\OldPoint.jar'
$classpath = "$jar;$Viewpoint;$Game;$ZombieBuddy"

function Invoke-PythonTest {
    param([string]$Path, [string[]]$Arguments = @())
    & python (Join-Path $repo $Path) @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Path failed" }
}

function Invoke-JavaTest {
    param([string]$Name, [string[]]$Arguments = @())
    & $java -cp "$testOut;$classpath" "oldpoint.viewpoint.$Name" @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Name failed" }
}

# Compile only the suites being run, into one isolated test output directory.
$tests = @()
if ($selected -contains 'Hooks') {
    $tests += 'TreeSelectionTest', 'GrassBudgetTest', 'RoomReadTest', 'TileMeshBoundsTest', 'TileVisibilityTest'
    $tests += 'RoomMemoryTest', 'SettingsSyncTest', 'HookInliningTest', 'CameraBlendTest', 'WindowSurfaceTest', 'ProjectionDepthTest', 'SquareObjectsTest', 'VisionHeadingTest', 'ControllerMenuLuaTest', 'GamepadMotionTest'
}
$occlusionTests = 'OcclusionRulesTest', 'CutawayGeometryTest', 'CutawayProjectionTest', 'OcclusionPerfTest', 'RoofEdgeBoundsTest', 'RoofAccentsTest', 'StairOcclusionTest', 'RoofUniformStateTest'
if ($selected -contains 'Occlusion') { $tests += $occlusionTests }
if ($selected -contains 'Reference') { $tests += 'NativeWallContour', 'NativeWallContourTest', 'CutawayProjectionTest' }
$testOut = Join-Path $repo 'java\build\suite-tests'
if ($tests.Count -gt 0) {
    New-Item -ItemType Directory -Force -Path $testOut | Out-Null
    $sources = @($tests | Select-Object -Unique | ForEach-Object { Join-Path $repo "java\tests\oldpoint\viewpoint\$_.java" })
    & $javac --release 17 -encoding UTF-8 -classpath $classpath -d $testOut @sources
    if ($LASTEXITCODE -ne 0) { throw 'Java test compilation failed' }
}

if ($selected -contains 'Camera') {
    foreach ($runner in @('run_camera_tests.py', 'run_orbit_tests.py', 'run_capture_tests.py', 'run_drawing_tests.py', 'run_zoom_tests.py')) {
        Invoke-PythonTest "java\tests\$runner" @('--jdk', $Jdk)
    }
}
if ($selected -contains 'Occlusion') {
    Invoke-PythonTest 'java\tests\run_cutaway_tests.py' @('--jdk', $Jdk, '--viewpoint', $Viewpoint)
    Invoke-PythonTest 'java\tests\run_object_fade_tests.py' @('--jdk', $Jdk)
    $media = Join-Path (Split-Path -Parent $Game) 'media'
    $tiles = Join-Path $media 'tile_definitions\newtiledefinitions.tiles'
    if (-not (Test-Path -LiteralPath $tiles)) {
        $tiles = Join-Path $media 'newtiledefinitions.tiles'
    }
    Invoke-PythonTest 'java\tests\run_opening_tests.py' @('--jdk', $Jdk, '--tiles', $tiles)
    foreach ($test in $occlusionTests) {
        Invoke-JavaTest $test
    }
}
if ($selected -contains 'Hooks') {
    Invoke-JavaTest 'RoomMemoryTest'
    Invoke-JavaTest 'RoomReadTest'
    Invoke-JavaTest 'TileMeshBoundsTest'
    Invoke-JavaTest 'TileVisibilityTest'
    Invoke-JavaTest 'HookInliningTest'
    & $java -cp "$testOut;$jar;$Game;$ZombieBuddy" oldpoint.viewpoint.SettingsSyncTest
    if ($LASTEXITCODE -ne 0) { throw 'SettingsSyncTest failed' }
    foreach ($fixture in 'settings_boot_test.lua', 'settings_test.lua') {
        Invoke-JavaTest 'ControllerMenuLuaTest' @(
            (Join-Path (Split-Path -Parent $Game) 'stdlib.lua'),
            (Join-Path $repo 'java/tests/settings_setup.lua'),
            (Join-Path $repo '42/media/lua/client/OldPoint_Options.lua'),
            (Join-Path $repo "java/tests/$fixture")
        )
    }
    Invoke-JavaTest 'ProjectionDepthTest'
    Invoke-JavaTest 'TreeSelectionTest'
    Invoke-JavaTest 'GrassBudgetTest'
    & $java '-Doldpoint.nativeGrass=true' -cp "$testOut;$classpath" 'oldpoint.viewpoint.GrassBudgetTest'
    if ($LASTEXITCODE -ne 0) { throw 'Native grass bypass test failed' }
    Invoke-JavaTest 'SquareObjectsTest'
    Invoke-JavaTest 'GamepadMotionTest'
    Invoke-JavaTest 'ControllerMenuLuaTest' @(
        (Join-Path (Split-Path -Parent $Game) 'stdlib.lua'),
        (Join-Path $repo 'java\tests\controller_item_menu_setup.lua'),
        (Join-Path $repo '42\media\lua\client\OldPoint_ControllerItemMenu.lua'),
        (Join-Path $repo 'java\tests\controller_item_menu_test.lua')
    )
    Invoke-JavaTest 'ControllerMenuLuaTest' @(
        (Join-Path (Split-Path -Parent $Game) 'stdlib.lua'),
        (Join-Path $repo 'java/tests/controller_backpack_setup.lua'),
        (Join-Path $repo '42/media/lua/client/OldPoint_ControllerBackpack.lua'),
        (Join-Path $repo 'java/tests/controller_backpack_test.lua')
    )
    $visionManifest = Join-Path $testOut 'vision-test.mf'
    Invoke-JavaTest 'ControllerMenuLuaTest' @(
        (Join-Path (Split-Path -Parent $Game) 'stdlib.lua'),
        (Join-Path $repo 'java\tests\controller_camera_setup.lua'),
        (Join-Path $repo 'java\tests\controller_reload_setup.lua'),
        (Join-Path $repo '42\media\lua\client\OldPoint_ButtonPrompts.lua'),
        (Join-Path $repo 'java\tests\controller_reload_test.lua')
    )
    Invoke-JavaTest 'ControllerMenuLuaTest' @(
        (Join-Path (Split-Path -Parent $Game) 'stdlib.lua'),
        (Join-Path $repo 'java\tests\controller_camera_setup.lua'),
        (Join-Path (Split-Path -Parent $Game) 'media\lua\client\ISUI\ISJoystickButtonRadialMenu.lua'),
        (Join-Path $repo 'java\tests\controller_camera_native_fixture.lua'),
        (Join-Path $repo '42\media\lua\client\OldPoint_ControllerCameraPanel.lua'),
        (Join-Path $repo 'java\tests\controller_camera_test.lua')
    )
    $visionAgent = Join-Path $testOut 'vision-test-agent.jar'
    Set-Content -LiteralPath $visionManifest -Encoding ascii -Value 'Premain-Class: oldpoint.viewpoint.VisionHeadingTest'
    & (Join-Path $Jdk 'bin\jar.exe') --create --file $visionAgent --manifest $visionManifest -C $testOut oldpoint/viewpoint
    if ($LASTEXITCODE -ne 0) { throw 'VisionHeadingTest agent packaging failed' }
    & $java "-javaagent:$visionAgent" -cp "$testOut;$classpath" 'oldpoint.viewpoint.VisionHeadingTest'
    if ($LASTEXITCODE -ne 0) { throw 'VisionHeadingTest failed' }
}
if ($selected -contains 'Reference') {
    Invoke-JavaTest 'NativeWallContourTest'
    $fixtures = Join-Path $repo 'java\build\projection-fixtures.tsv'
    Invoke-PythonTest 'tools\verify_native_cutaway_projection.py' @(
        '--game-jar', $Game, '--jdk', $Jdk,
        '--output', (Join-Path $repo 'java\build\projection-reference.json'), '--fixtures', $fixtures
    )
    Invoke-JavaTest 'CutawayProjectionTest' @($fixtures)
    Invoke-PythonTest 'tools\verify_wall_contour_model.py' @('--jdk', $Jdk)
}
Write-Output "Passed suites: $($selected -join ', '). Distribution JAR and installed mods were not changed."
