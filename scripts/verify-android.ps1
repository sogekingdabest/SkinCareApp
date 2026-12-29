[CmdletBinding()]
param(
    [string] $JavaHome,
    [switch] $Offline,
    [switch] $IncludeRelease
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot

function Get-JdkProblem([string] $Path) {
    # Devuelve por qué la carpeta no sirve para ejecutar Gradle, o $null si sirve.
    if (-not (Test-Path -LiteralPath $Path -PathType Container)) { return 'la carpeta no existe' }
    foreach ($file in 'bin\java.exe', 'bin\javac.exe', 'lib\jvm.cfg') {
        if (-not (Test-Path -LiteralPath (Join-Path $Path $file))) { return "falta $file" }
    }
    $versionLine = Select-String -LiteralPath (Join-Path $Path 'release') -Pattern '^JAVA_VERSION="(\d+)' -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if ($versionLine) {
        $major = [int] $versionLine.Matches[0].Groups[1].Value
        if ($major -lt 17) { return "es Java $major y Gradle 9 necesita JDK 17 o posterior" }
    }
    $ErrorActionPreference = 'Continue'
    & (Join-Path $Path 'bin\java.exe') -version 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { return "java.exe no arranca (código $LASTEXITCODE)" }
    return $null
}

function Get-GradleUserHome {
    # Todos los worktrees comparten la caché de Gradle del checkout principal: cada copia
    # ocupa varios GB. Las compilaciones (app/build) siguen siendo de cada worktree.
    # Sin git, o fuera de un clon normal, se usa la carpeta del propio proyecto.
    $ErrorActionPreference = 'Continue'
    if (Get-Command git -ErrorAction SilentlyContinue) {
        $commonDir = [string] (& git -C $projectRoot rev-parse --path-format=absolute --git-common-dir 2>$null)
        if ($LASTEXITCODE -eq 0 -and $commonDir -and (Split-Path -Leaf $commonDir) -eq '.git') {
            $mainRoot = Split-Path -Parent $commonDir
            if (Test-Path -LiteralPath (Join-Path $mainRoot 'gradlew.bat') -PathType Leaf) {
                return Join-Path $mainRoot '.gradle-user-home'
            }
        }
    }
    return Join-Path $projectRoot '.gradle-user-home'
}

if ($JavaHome) {
    $problem = Get-JdkProblem $JavaHome
    if ($problem) { throw "JavaHome no sirve como JDK ($problem): $JavaHome" }
} else {
    # Usar el mismo runtime que Android Studio evita diferencias con el IDE. Si está
    # incompleto o es demasiado antiguo se prueba JAVA_HOME y después el java del PATH.
    $candidates = @(
        @{ Name = 'el JBR de Android Studio'; Path = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr' }
        @{ Name = 'JAVA_HOME'; Path = $env:JAVA_HOME }
    )
    $javaCommand = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCommand) {
        $candidates += @{ Name = 'el java del PATH'; Path = Split-Path -Parent (Split-Path -Parent $javaCommand.Source) }
    }
    foreach ($candidate in $candidates) {
        if (-not $candidate.Path -or -not (Test-Path -LiteralPath $candidate.Path)) { continue }
        $problem = Get-JdkProblem $candidate.Path
        if (-not $problem) {
            $JavaHome = $candidate.Path
            break
        }
        Write-Warning "Se descarta $($candidate.Name) ($problem): $($candidate.Path)"
    }
    if (-not $JavaHome) {
        throw 'No se encontró un JDK 17 o posterior utilizable; indica uno con -JavaHome.'
    }
}

$JavaHome = (Resolve-Path -LiteralPath $JavaHome).Path

$previousEnvironment = @{
    JAVA_HOME = $env:JAVA_HOME
    GRADLE_USER_HOME = $env:GRADLE_USER_HOME
    ANDROID_USER_HOME = $env:ANDROID_USER_HOME
}

$gradleArguments = @(
    '--no-daemon', '--no-watch-fs', '--max-workers=2', '--console=plain', '--continue',
    ':app:assembleDebug', ':app:testDebugUnitTest', '--rerun', ':app:lintDebug'
)
if ($Offline) { $gradleArguments += '--offline' }
if ($IncludeRelease) { $gradleArguments += ':app:assembleRelease' }

Push-Location -LiteralPath $projectRoot
try {
    $env:JAVA_HOME = $JavaHome
    $env:GRADLE_USER_HOME = Get-GradleUserHome
    $env:ANDROID_USER_HOME = Join-Path $projectRoot '.android-user-home'
    Write-Host "JDK: $JavaHome"
    Write-Host "Gradle: $env:GRADLE_USER_HOME"
    & (Join-Path $projectRoot 'gradlew.bat') @gradleArguments
    if ($LASTEXITCODE -ne 0) {
        throw "La verificación de Android falló (Gradle: $LASTEXITCODE)."
    }
} finally {
    $env:JAVA_HOME = $previousEnvironment.JAVA_HOME
    $env:GRADLE_USER_HOME = $previousEnvironment.GRADLE_USER_HOME
    $env:ANDROID_USER_HOME = $previousEnvironment.ANDROID_USER_HOME
    Pop-Location
}
