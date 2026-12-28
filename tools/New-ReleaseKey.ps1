<#
Makes the key that signs MIXTape's releases, and the settings file from which Gradle takes it. Both go into .mixtape in your
user folder, outside the repository. Back up that folder and remember the password: without the key, an installed MIXTape
cannot be updated.
#>
param(
    [string]$Jdk = $env:JAVA_HOME,
    [string]$Folder = (Join-Path $HOME '.mixtape'),
    [securestring]$Password
)
$ErrorActionPreference = 'Stop'
$keytool = if ($Jdk) { Join-Path $Jdk 'bin\keytool.exe' } else { 'keytool' }
if (-not (Get-Command $keytool -ErrorAction SilentlyContinue)) { throw 'keytool was not found. Give the folder of JDK 17 with -Jdk.' }
$key = Join-Path $Folder 'mixtape-release.jks'
$settings = Join-Path $Folder 'signing.properties'
if ((Test-Path $key) -or (Test-Path $settings)) { throw "There is a key in $Folder already. It is left as it is." }

if ($Password) { $plain = [Net.NetworkCredential]::new('', $Password).Password }
else {
    $plain = [Net.NetworkCredential]::new('', (Read-Host 'Choose a password for the key' -AsSecureString)).Password
    if ($plain -cne [Net.NetworkCredential]::new('', (Read-Host 'Type it again' -AsSecureString)).Password) { throw 'The two passwords differ. Nothing was made.' }
}
if ($plain -cnotmatch '^[!-~]{8,}$') { throw 'Use at least 8 letters, digits or signs, without spaces. Nothing was made.' }

New-Item -ItemType Directory -Force $Folder | Out-Null
$env:MIXTAPE_KEY_PASSWORD = $plain
try {
    & $keytool -genkeypair -keystore $key -storetype PKCS12 -alias mixtape -keyalg RSA -keysize 4096 -validity 10950 -dname 'CN=MIXTape, O=HolagundiWorks' -storepass:env MIXTAPE_KEY_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw 'keytool could not make the key.' }
} finally { Remove-Item Env:\MIXTAPE_KEY_PASSWORD }
$text = "storeFile=$($key.Replace('\', '/'))`nkeyAlias=mixtape`npassword=$($plain.Replace('\', '\\'))`n"
[IO.File]::WriteAllText($settings, $text)
Write-Host "Made $key. Back up the folder $Folder, and keep the password somewhere safe."
