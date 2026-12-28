<#
  A2Z DroidHub — Windows PC Monitor Helper
  Streams live CPU, RAM, Disk, Network and available CPU temperature sensors over an
  encrypted local TCP connection (RSA-2048 OAEP + AES-256-CBC + HMAC-SHA256) authenticated
  with a 6-digit pairing code. No external installs required on Windows 10/11.
#>

param(
    [int]$TcpPort = 48720,
    [int]$DiscoveryPort = 48721
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Web.Extensions | Out-Null

$PcName = $env:COMPUTERNAME
$Rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$CodeBytes = New-Object byte[] 4
$Rng.GetBytes($CodeBytes)
$PairingCode = (([BitConverter]::ToUInt32($CodeBytes, 0) % 900000) + 100000).ToString()

function ConvertTo-JsonStr([hashtable]$Obj) {
    $ser = New-Object System.Web.Script.Serialization.JavaScriptSerializer
    return $ser.Serialize($Obj)
}

function ConvertFrom-JsonStr([string]$Json) {
    $ser = New-Object System.Web.Script.Serialization.JavaScriptSerializer
    return $ser.DeserializeObject($Json)
}

function Get-PairingAuthKey([string]$Code, [byte[]]$ServerNonce, [byte[]]$ClientNonce) {
    $codeBytes = [System.Text.Encoding]::UTF8.GetBytes($Code.Trim())
    $salt = New-Object byte[] ($ServerNonce.Length + $ClientNonce.Length)
    [Array]::Copy($ServerNonce, 0, $salt, 0, $ServerNonce.Length)
    [Array]::Copy($ClientNonce, 0, $salt, $ServerNonce.Length, $ClientNonce.Length)

    $hmac = New-Object System.Security.Cryptography.HMACSHA256 (,$codeBytes)
    $current = $hmac.ComputeHash($salt)
    for ($r = 1; $r -lt 4096; $r++) {
        $current = $hmac.ComputeHash($current)
    }
    $hmac.Dispose()
    return ,$current
}

function Test-ByteArrayEqual([byte[]]$A, [byte[]]$B) {
    if ($null -eq $A -or $null -eq $B -or $A.Length -ne $B.Length) { return $false }
    $diff = 0
    for ($i = 0; $i -lt $A.Length; $i++) { $diff = $diff -bor ($A[$i] -bxor $B[$i]) }
    return ($diff -eq 0)
}

function Write-LengthFrame([System.IO.Stream]$Stream, [byte[]]$Payload) {
    $lenBytes = [BitConverter]::GetBytes([System.Net.IPAddress]::HostToNetworkOrder($Payload.Length))
    $Stream.Write($lenBytes, 0, 4)
    $Stream.Write($Payload, 0, $Payload.Length)
    $Stream.Flush()
}

function Read-Exact([System.IO.Stream]$Stream, [int]$Count) {
    $buf = New-Object byte[] $Count
    $read = 0
    while ($read -lt $Count) {
        $n = $Stream.Read($buf, $read, $Count - $read)
        if ($n -le 0) { throw "Client disconnected" }
        $read += $n
    }
    return ,$buf
}

function Read-LengthFrame([System.IO.Stream]$Stream, [int]$MaxBytes = 131072) {
    $lenBytes = Read-Exact $Stream 4
    $len = [System.Net.IPAddress]::NetworkToHostOrder([BitConverter]::ToInt32($lenBytes, 0))
    if ($len -le 0 -or $len -gt $MaxBytes) { throw "Invalid frame length: $len" }
    return ,(Read-Exact $Stream $len)
}

function Protect-Frame([byte[]]$AesKey, [byte[]]$MacKey, [long]$Seq, [byte[]]$Plaintext) {
    $aes = New-Object System.Security.Cryptography.AesManaged
    $aes.KeySize = 256
    $aes.Mode = [System.Security.Cryptography.CipherMode]::CBC
    $aes.Padding = [System.Security.Cryptography.PaddingMode]::PKCS7
    $aes.Key = $AesKey
    $aes.GenerateIV()
    $iv = $aes.IV

    $enc = $aes.CreateEncryptor()
    $cipherBytes = $enc.TransformFinalBlock($Plaintext, 0, $Plaintext.Length)
    $enc.Dispose()
    $aes.Dispose()

    $headerLen = 8 + 16 + 4 + $cipherBytes.Length
    $frame = New-Object byte[] ($headerLen + 32)
    $seqBe = [BitConverter]::GetBytes([System.Net.IPAddress]::HostToNetworkOrder([long]$Seq))
    $lenBe = [BitConverter]::GetBytes([System.Net.IPAddress]::HostToNetworkOrder([int]$cipherBytes.Length))
    [Array]::Copy($seqBe, 0, $frame, 0, 8)
    [Array]::Copy($iv, 0, $frame, 8, 16)
    [Array]::Copy($lenBe, 0, $frame, 24, 4)
    [Array]::Copy($cipherBytes, 0, $frame, 28, $cipherBytes.Length)

    $hmac = New-Object System.Security.Cryptography.HMACSHA256 (,$MacKey)
    $tag = $hmac.ComputeHash($frame, 0, $headerLen)
    $hmac.Dispose()
    [Array]::Copy($tag, 0, $frame, $headerLen, 32)
    return ,$frame
}

function Get-RealPcTelemetry($State) {
    # CPU %
    $cpuPct = 0
    try {
        $c = Get-Counter '\Processor(_Total)\% Processor Time' -ErrorAction Stop
        $cpuPct = [int][Math]::Round([Math]::Max(0, [Math]::Min(100, $c.CounterSamples[0].CookedValue)))
    } catch {
        try {
            $cpuPct = [int](Get-CimInstance Win32_Processor | Measure-Object -Property LoadPercentage -Average).Average
        } catch { $cpuPct = 0 }
    }

    # RAM %
    $ramPct = 0
    $ramDetail = ''
    try {
        $os = Get-CimInstance Win32_OperatingSystem
        $totalKb = [double]$os.TotalVisibleMemorySize
        $freeKb = [double]$os.FreePhysicalMemory
        if ($totalKb -gt 0) {
            $usedKb = $totalKb - $freeKb
            $ramPct = [int][Math]::Round(($usedKb / $totalKb) * 100.0)
            $ramDetail = ("{0:N1} / {1:N1} GB" -f ($usedKb / 1MB), ($totalKb / 1MB))
        }
    } catch {}

    # Disk % (System drive or fixed disks)
    $diskPct = 0
    $diskDetail = ''
    try {
        $disks = Get-CimInstance Win32_LogicalDisk -Filter "DriveType=3"
        $totalSize = 0.0
        $freeSpace = 0.0
        foreach ($d in $disks) {
            $totalSize += [double]$d.Size
            $freeSpace += [double]$d.FreeSpace
        }
        if ($totalSize -gt 0) {
            $usedSpace = $totalSize - $freeSpace
            $diskPct = [int][Math]::Round(($usedSpace / $totalSize) * 100.0)
            $diskDetail = ("{0:N0} / {1:N0} GB" -f ($usedSpace / 1GB), ($totalSize / 1GB))
        }
    } catch {}

    # CPU temperature: check LibreHardwareMonitor / OpenHardwareMonitor WMI first, then ACPI thermal zone. Never fake!
    $tempC = $null
    $tempNote = $null
    try {
        $lhm = Get-CimInstance -Namespace root/LibreHardwareMonitor -ClassName Sensor -ErrorAction SilentlyContinue |
            Where-Object { $_.SensorType -eq 'Temperature' -and $_.Name -match 'CPU|Package|Core' } |
            Select-Object -First 1
        if ($null -ne $lhm -and $null -ne $lhm.Value) {
            $tempC = [int][Math]::Round([double]$lhm.Value)
        }
    } catch {}
    if ($null -eq $tempC) {
        try {
            $ohm = Get-CimInstance -Namespace root/OpenHardwareMonitor -ClassName Sensor -ErrorAction SilentlyContinue |
                Where-Object { $_.SensorType -eq 'Temperature' -and $_.Name -match 'CPU|Package|Core' } |
                Select-Object -First 1
            if ($null -ne $ohm -and $null -ne $ohm.Value) {
                $tempC = [int][Math]::Round([double]$ohm.Value)
            }
        } catch {}
    }
    if ($null -eq $tempC) {
        try {
            $tz = Get-CimInstance -Namespace root/WMI -ClassName MSAcpi_ThermalZoneTemperature -ErrorAction Stop | Select-Object -First 1
            if ($null -ne $tz -and $tz.CurrentTemperature -gt 0) {
                $cVal = ($tz.CurrentTemperature - 2732.0) / 10.0
                if ($cVal -gt 5 -and $cVal -lt 130) { $tempC = [int][Math]::Round($cVal) }
            }
        } catch {
            $tempNote = 'Run LibreHardwareMonitor or Admin for CPU temp'
        }
    }

    # Network Down / Up MB/s delta across active interfaces
    $downMBps = 0.0
    $upMBps = 0.0
    try {
        $now = [DateTime]::UtcNow
        $rxTotal = 0L
        $txTotal = 0L
        foreach ($nic in [System.Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces()) {
            if ($nic.OperationalStatus -eq [System.Net.NetworkInformation.OperationalStatus]::Up -and
                $nic.NetworkInterfaceType -ne [System.Net.NetworkInformation.NetworkInterfaceType]::Loopback) {
                $stats = $nic.GetIPStatistics()
                $rxTotal += $stats.BytesReceived
                $txTotal += $stats.BytesSent
            }
        }
        if ($State.PrevTime -ne $null) {
            $sec = ($now - $State.PrevTime).TotalSeconds
            if ($sec -gt 0.1) {
                $downMBps = [Math]::Max(0.0, ($rxTotal - $State.PrevRx) / $sec / 1048576.0)
                $upMBps = [Math]::Max(0.0, ($txTotal - $State.PrevTx) / $sec / 1048576.0)
            }
        }
        $State.PrevTime = $now
        $State.PrevRx = $rxTotal
        $State.PrevTx = $txTotal
    } catch {}

    return @{
        pcName = $PcName
        cpuPercent = $cpuPct
        ramPercent = $ramPct
        ramDetail = $ramDetail
        cpuTempCelsius = $tempC
        cpuTempNote = $tempNote
        diskUsedPercent = $diskPct
        diskDetail = $diskDetail
        netDownMBps = [Math]::Round($downMBps, 2)
        netUpMBps = [Math]::Round($upMBps, 2)
    }
}

# Start background UDP discovery responder runspace
$UdpRunspace = [RunspaceFactory]::CreateRunspace()
$UdpRunspace.Open()
$UdpPowerShell = [PowerShell]::Create()
$UdpPowerShell.Runspace = $UdpRunspace
$null = $UdpPowerShell.AddScript({
    param($PcName, $TcpPort, $DiscoveryPort)
    $udp = New-Object System.Net.Sockets.UdpClient($DiscoveryPort)
    $ep = New-Object System.Net.IPEndPoint([System.Net.IPAddress]::Any, 0)
    while ($true) {
        try {
            $data = $udp.Receive([ref]$ep)
            $msg = [System.Text.Encoding]::UTF8.GetString($data)
            if ($msg -eq 'A2Z_DROIDHUB_PCMON_DISCOVER') {
                $reply = [System.Text.Encoding]::UTF8.GetBytes("A2Z_PCMON_HERE|$PcName|$TcpPort")
                $null = $udp.Send($reply, $reply.Length, $ep)
            }
        } catch {
            Start-Sleep -Milliseconds 100
        }
    }
}).AddArgument($PcName).AddArgument($TcpPort).AddArgument($DiscoveryPort)
$null = $UdpPowerShell.BeginInvoke()

$LocalIps = [System.Net.Dns]::GetHostAddresses([System.Net.Dns]::GetHostName()) |
    Where-Object { $_.AddressFamily -eq [System.Net.Sockets.AddressFamily]::InterNetwork } |
    ForEach-Object { $_.IPAddressToString }

Clear-Host
Write-Host "=================================================" -ForegroundColor Cyan
Write-Host "  A2Z DroidHub — PC Monitor Windows Helper" -ForegroundColor Cyan
Write-Host "=================================================" -ForegroundColor Cyan
Write-Host "  PC Name      : $PcName"
Write-Host "  Local IP(s)  : $($LocalIps -join ', ')"
Write-Host "  TCP Port     : $TcpPort"
Write-Host "  Pairing Code : $PairingCode" -ForegroundColor Yellow
Write-Host "=================================================" -ForegroundColor Cyan
Write-Host "Open PC Monitor on your phone, enter this pairing code,"
Write-Host "and keep this window open. Press Ctrl+C to stop."
Write-Host ""

$Listener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Any, $TcpPort)
$Listener.Start()

$FailedAttempts = 0

try {
    while ($true) {
        $Client = $Listener.AcceptTcpClient()
        $Client.NoDelay = $true
        $Client.ReceiveTimeout = 10000
        $Client.SendTimeout = 10000
        $Stream = $Client.GetStream()
        $Rsa = New-Object System.Security.Cryptography.RSACryptoServiceProvider(2048)

        try {
            $pubParams = $Rsa.ExportParameters($false)
            $serverNonce = New-Object byte[] 16
            $Rng.GetBytes($serverNonce)

            $hello = @{
                pcName = $PcName
                modulus = [Convert]::ToBase64String($pubParams.Modulus)
                exponent = [Convert]::ToBase64String($pubParams.Exponent)
                serverNonce = [Convert]::ToBase64String($serverNonce)
            }
            Write-LengthFrame $Stream ([System.Text.Encoding]::UTF8.GetBytes((ConvertTo-JsonStr $hello)))

            $authBytes = Read-LengthFrame $Stream
            $authObj = ConvertFrom-JsonStr ([System.Text.Encoding]::UTF8.GetString($authBytes))
            $clientNonce = [Convert]::FromBase64String([string]$authObj['clientNonce'])
            $clientTag = [Convert]::FromBase64String([string]$authObj['authTag'])
            $encKeys = [Convert]::FromBase64String([string]$authObj['encKeys'])

            $authKey = Get-PairingAuthKey $PairingCode $serverNonce $clientNonce
            $hmac = New-Object System.Security.Cryptography.HMACSHA256 (,$authKey)
            $tagBuf = New-Object System.IO.MemoryStream
            $tagBuf.Write($serverNonce, 0, $serverNonce.Length)
            $tagBuf.Write($clientNonce, 0, $clientNonce.Length)
            $tagBuf.Write($pubParams.Modulus, 0, $pubParams.Modulus.Length)
            $tagBuf.Write($pubParams.Exponent, 0, $pubParams.Exponent.Length)
            $expectedTag = $hmac.ComputeHash($tagBuf.ToArray())
            $hmac.Dispose()
            $tagBuf.Dispose()

            if (-not (Test-ByteArrayEqual $clientTag $expectedTag)) {
                $FailedAttempts++
                Write-Host "[!] Rejected connection: wrong pairing code" -ForegroundColor Red
                $errJson = ConvertTo-JsonStr @{ status = 'error'; message = 'Wrong pairing code' }
                Write-LengthFrame $Stream ([System.Text.Encoding]::UTF8.GetBytes($errJson))
                Start-Sleep -Milliseconds ([Math]::Min(5000, $FailedAttempts * 1000))
                continue
            }

            $FailedAttempts = 0
            $keyBytes = $Rsa.Decrypt($encKeys, $true)
            if ($keyBytes.Length -ne 64) { throw "Invalid key payload" }
            $aesKey = New-Object byte[] 32
            $macKey = New-Object byte[] 32
            [Array]::Copy($keyBytes, 0, $aesKey, 0, 32)
            [Array]::Copy($keyBytes, 32, $macKey, 0, 32)

            $seq = 0L
            $ackBytes = [System.Text.Encoding]::UTF8.GetBytes((ConvertTo-JsonStr @{ status = 'ok'; pcName = $PcName }))
            Write-LengthFrame $Stream (Protect-Frame $aesKey $macKey $seq $ackBytes)
            $seq++

            Write-Host "[+] Phone connected (encrypted)" -ForegroundColor Green
            $netState = @{ PrevTime = $null; PrevRx = 0L; PrevTx = 0L }
            $null = Get-RealPcTelemetry $netState

            while ($Client.Connected) {
                $telemetry = Get-RealPcTelemetry $netState
                $jsonBytes = [System.Text.Encoding]::UTF8.GetBytes((ConvertTo-JsonStr $telemetry))
                $encFrame = Protect-Frame $aesKey $macKey $seq $jsonBytes
                Write-LengthFrame $Stream $encFrame
                $seq++
                Start-Sleep -Milliseconds 1000
            }
        } catch {
            Write-Host "[-] Session ended: $($_.Exception.Message)" -ForegroundColor DarkGray
        } finally {
            try { $Rsa.Dispose() } catch {}
            try { $Stream.Dispose() } catch {}
            try { $Client.Close() } catch {}
        }
    }
} finally {
    try { $Listener.Stop() } catch {}
    try { $UdpPowerShell.Stop(); $UdpRunspace.Close() } catch {}
}
