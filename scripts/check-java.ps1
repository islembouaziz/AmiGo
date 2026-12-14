param([string]$JdkHome = $env:JAVA_HOME, [string]$MavenRepository = "$env:USERPROFILE/.m2/repository", [switch]$CompileOnly)
$ErrorActionPreference = 'Stop'
$projectDir = Split-Path -Parent $PSScriptRoot
if (-not $JdkHome) {
    $compiler = Get-Command javac -ErrorAction SilentlyContinue
    if ($compiler) { $JdkHome = Split-Path -Parent (Split-Path -Parent $compiler.Source) }
}
if (-not $JdkHome -or -not (Test-Path -LiteralPath "$JdkHome/bin/javac.exe")) { throw 'Pass -JdkHome with a JDK 9+ installation (compiles Java 8 bytecode).' }
$outputDir = Join-Path $projectDir '.verification'
$classesDir = Join-Path $outputDir 'classes'
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null
$jarPaths = Get-ChildItem -LiteralPath $MavenRepository -Recurse -Filter '*.jar' | Where-Object {
    $_.FullName -match '(org[\\/]eclipse[\\/]jetty|org[\\/]apache[\\/]activemq|org[\\/]slf4j|com[\\/]google[\\/]code[\\/]gson|com[\\/]sparkjava|javax[\\/]servlet|jakarta[\\/]jms|org[\\/]fusesource[\\/]hawtbuf|com[\\/]h2database)'
} | Select-Object -ExpandProperty FullName
if (-not $jarPaths) { throw 'Dependencies are missing. Run mvn package first to populate the Maven cache.' }
$classpath = ($jarPaths -join ';')
$sourcePaths = @('common','server','client','gateway') | ForEach-Object {
    Get-ChildItem -LiteralPath (Join-Path $projectDir "$_/src/main/java") -Recurse -Filter '*.java'
} | Select-Object -ExpandProperty FullName
$testDir = Join-Path $projectDir 'tests/java'
if (Test-Path -LiteralPath $testDir) { $sourcePaths += Get-ChildItem -LiteralPath $testDir -Filter '*.java' | Select-Object -ExpandProperty FullName }
$arguments = @('--release', '8', '-encoding', 'UTF-8', '-cp', ('"' + $classpath.Replace('\','/') + '"'), '-d', ('"' + $classesDir.Replace('\','/') + '"'))
$arguments += $sourcePaths | ForEach-Object { '"' + $_.Replace('\','/') + '"' }
$argFile = Join-Path $outputDir 'javac.args'
[IO.File]::WriteAllLines($argFile, $arguments, (New-Object System.Text.UTF8Encoding($false)))
& "$JdkHome/bin/javac.exe" "@$argFile"
if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed.' }
Copy-Item -Path "$projectDir/common/src/main/resources/*" -Destination $classesDir -Recurse -Force
$runtimeClasspath = "$classesDir;$classpath"
[IO.File]::WriteAllText((Join-Path $outputDir 'classpath.txt'), $runtimeClasspath)
Write-Output 'Compiled all four Java modules for Java 8.'
if (-not $CompileOnly) {
    & "$JdkHome/bin/java.exe" -cp $runtimeClasspath RegressionTests
    if ($LASTEXITCODE -ne 0) { throw 'Java regression tests failed.' }
}
