# Re-copies the 10-level DEVBOX config files used by TenLevelSinglesTest into the test resources.
# dungeon_10level.json is hand-written (a minimal dungeon inheriting the three) and is not copied.
$settings = Join-Path $env:USERPROFILE "curseforge\minecraft\Instances\Arcana Quest DEVBOX\config\roguelike_dungeons\settings"
$target = Join-Path $PSScriptRoot "..\roguelike-core\src\test\resources\devbox-10level"
Copy-Item (Join-Path $settings "layout\layout_10level.json") $target -Force
Copy-Item (Join-Path $settings "rooms\rooms_10level.json") $target -Force
Copy-Item (Join-Path $settings "theme\theme_10level.json") $target -Force
Write-Host "Refreshed 10-level snapshot in $target"
