$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$jar = Join-Path $PSScriptRoot 'backend-java/target/online-shopping.jar'
if (!(Test-Path $jar)) {
    . ./scripts/java-env.ps1
    $java=Initialize-ShopJava
    Invoke-ShopMaven -MavenArguments @('-f','backend-java/pom.xml','-DskipTests','package')
} else {
    $java='java.exe'
    if($env:SHOP_JAVA_HOME){$java=Join-Path $env:SHOP_JAVA_HOME 'bin/java.exe'}
}
if (!$env:AGENT_KEY) {
    $env:AGENT_KEY=[guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N')
    Write-Host 'Local only. A temporary API key was generated. Set AGENT_KEY before launch for integration.'
}
if (!$env:SHOP_PORT){$env:SHOP_PORT='8006'}
if (!$env:SHOP_DB_PATH){$env:SHOP_DB_PATH=Join-Path $PSScriptRoot 'data/agent-demo.db'}
if (!$env:SHOP_PUBLIC_URL){$env:SHOP_PUBLIC_URL="http://127.0.0.1:$env:SHOP_PORT"}
Write-Host "Open $env:SHOP_PUBLIC_URL/challenge-c"
& $java '-Dfile.encoding=UTF-8' -jar $jar
exit $LASTEXITCODE
