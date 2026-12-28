<#
  A2Z DroidHub — Second Screen Windows Helper
  Streams a secondary (or Virtual Display Driver) monitor over an encrypted local TCP socket
  (RSA-2048 OAEP + AES-256-CBC + HMAC-SHA256) authenticated with a 6-digit pairing code,
  and maps phone touch/scroll back to the selected Windows display.
  Uses compiled in-memory C# 5 (.NET 4.x built into Windows 10/11) — zero extra runtime installs.
  Works with the MIT-licensed Virtual Display Driver (VirtualDrivers/Virtual-Display-Driver).
#>

param(
    [int]$TcpPort = 48730,
    [int]$DiscoveryPort = 48731
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Web.Extensions | Out-Null
Add-Type -AssemblyName System.Drawing | Out-Null
Add-Type -AssemblyName System.Windows.Forms | Out-Null

$CSharpNative = @'
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows.Forms;

public static class DroidHubScreenNative {
    [DllImport("user32.dll")]
    public static extern bool SetProcessDPIAware();

    [DllImport("user32.dll")]
    public static extern bool SetCursorPos(int X, int Y);

    [DllImport("user32.dll")]
    public static extern void mouse_event(uint dwFlags, int dx, int dy, int dwData, UIntPtr dwExtraInfo);

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Auto)]
    public struct DISPLAY_DEVICE {
        public int cb;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)]
        public string DeviceName;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)]
        public string DeviceString;
        public int StateFlags;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)]
        public string DeviceID;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)]
        public string DeviceKey;
    }

    [DllImport("user32.dll", CharSet = CharSet.Auto)]
    public static extern bool EnumDisplayDevices(string lpDevice, uint iDevNum, ref DISPLAY_DEVICE lpDisplayDevice, uint dwFlags);

    private const uint MOUSEEVENTF_LEFTDOWN = 0x0002;
    private const uint MOUSEEVENTF_LEFTUP = 0x0004;
    private const uint MOUSEEVENTF_RIGHTDOWN = 0x0008;
    private const uint MOUSEEVENTF_RIGHTUP = 0x0010;
    private const uint MOUSEEVENTF_WHEEL = 0x0800;

    private static ImageCodecInfo _jpegCodec;

    static DroidHubScreenNative() {
        foreach (ImageCodecInfo codec in ImageCodecInfo.GetImageEncoders()) {
            if (codec.MimeType == "image/jpeg") {
                _jpegCodec = codec;
                break;
            }
        }
    }

    public static string GetAdapterDescription(string screenDeviceName) {
        try {
            DISPLAY_DEVICE d = new DISPLAY_DEVICE();
            d.cb = Marshal.SizeOf(d);
            uint i = 0;
            while (EnumDisplayDevices(null, i, ref d, 0)) {
                if (string.Equals(d.DeviceName, screenDeviceName, StringComparison.OrdinalIgnoreCase)) {
                    return d.DeviceString ?? "";
                }
                i++;
                d.cb = Marshal.SizeOf(d);
            }
        } catch {}
        return "";
    }

    public static byte[] CaptureDisplayJpeg(
        int left, int top, int width, int height,
        int maxLongEdge, long jpegQuality,
        out int outWidth, out int outHeight
    ) {
        if (width <= 0) width = 1280;
        if (height <= 0) height = 720;

        float scale = 1.0f;
        int longEdge = Math.Max(width, height);
        if (maxLongEdge > 0 && longEdge > maxLongEdge) {
            scale = (float)maxLongEdge / (float)longEdge;
        }
        outWidth = Math.Max(2, (int)Math.Round(width * scale));
        outHeight = Math.Max(2, (int)Math.Round(height * scale));

        using (Bitmap fullBmp = new Bitmap(width, height, PixelFormat.Format32bppRgb)) {
            using (Graphics g = Graphics.FromImage(fullBmp)) {
                g.CopyFromScreen(left, top, 0, 0, new Size(width, height), CopyPixelOperation.SourceCopy);
            }

            Bitmap targetBmp = fullBmp;
            Bitmap scaledBmp = null;
            if (outWidth != width || outHeight != height) {
                scaledBmp = new Bitmap(outWidth, outHeight, PixelFormat.Format32bppRgb);
                using (Graphics sg = Graphics.FromImage(scaledBmp)) {
                    sg.InterpolationMode = (jpegQuality >= 75)
                        ? InterpolationMode.HighQualityBilinear
                        : InterpolationMode.Bilinear;
                    sg.DrawImage(fullBmp, 0, 0, outWidth, outHeight);
                }
                targetBmp = scaledBmp;
            }

            try {
                using (MemoryStream ms = new MemoryStream()) {
                    if (_jpegCodec != null) {
                        using (EncoderParameters ep = new EncoderParameters(1)) {
                            ep.Param[0] = new EncoderParameter(Encoder.Quality, jpegQuality);
                            targetBmp.Save(ms, _jpegCodec, ep);
                        }
                    } else {
                        targetBmp.Save(ms, ImageFormat.Jpeg);
                    }
                    return ms.ToArray();
                }
            } finally {
                if (scaledBmp != null) scaledBmp.Dispose();
            }
        }
    }

    public static void InjectMouseAction(
        int left, int top, int width, int height,
        string action, double nx, double ny, int scrollDelta
    ) {
        double cx = Math.Max(0.0, Math.Min(1.0, nx));
        double cy = Math.Max(0.0, Math.Min(1.0, ny));
        int px = left + (int)Math.Round(cx * Math.Max(1, width - 1));
        int py = top + (int)Math.Round(cy * Math.Max(1, height - 1));

        SetCursorPos(px, py);

        if (action == "down") {
            mouse_event(MOUSEEVENTF_LEFTDOWN, 0, 0, 0, UIntPtr.Zero);
        } else if (action == "up") {
            mouse_event(MOUSEEVENTF_LEFTUP, 0, 0, 0, UIntPtr.Zero);
        } else if (action == "click") {
            mouse_event(MOUSEEVENTF_LEFTDOWN, 0, 0, 0, UIntPtr.Zero);
            mouse_event(MOUSEEVENTF_LEFTUP, 0, 0, 0, UIntPtr.Zero);
        } else if (action == "right_click") {
            mouse_event(MOUSEEVENTF_RIGHTDOWN, 0, 0, 0, UIntPtr.Zero);
            mouse_event(MOUSEEVENTF_RIGHTUP, 0, 0, 0, UIntPtr.Zero);
        } else if (action == "scroll") {
            mouse_event(MOUSEEVENTF_WHEEL, 0, 0, scrollDelta, UIntPtr.Zero);
        }
    }
}
'@

Add-Type -TypeDefinition $CSharpNative -ReferencedAssemblies @('System.Drawing', 'System.Windows.Forms') | Out-Null
[DroidHubScreenNative]::SetProcessDPIAware() | Out-Null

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

function Get-DisplaySnapshotInfo {
    $screens = [System.Windows.Forms.Screen]::AllScreens
    $list = @()
    $virtualIdx = -1
    $secondaryIdx = -1
    $primaryIdx = 0
    for ($i = 0; $i -lt $screens.Length; $i++) {
        $s = $screens[$i]
        $adapter = [DroidHubScreenNative]::GetAdapterDescription($s.DeviceName)
        $isVdd = ($adapter -match 'Idd|Virtual|Sudo|MTT|Display')
        if (-not $s.Primary) {
            if ($secondaryIdx -lt 0) { $secondaryIdx = $i }
            if ($isVdd -and $virtualIdx -lt 0) { $virtualIdx = $i }
        } else {
            $primaryIdx = $i
        }
        $list += @{
            index = $i
            name = $s.DeviceName
            adapter = $adapter
            width = $s.Bounds.Width
            height = $s.Bounds.Height
            left = $s.Bounds.Left
            top = $s.Bounds.Top
            isPrimary = [bool]$s.Primary
            isVirtual = [bool](-not $s.Primary -and $isVdd)
        }
    }
    $chosenIdx = if ($virtualIdx -ge 0) { $virtualIdx } elseif ($secondaryIdx -ge 0) { $secondaryIdx } else { $primaryIdx }
    return @{
        count = $screens.Length
        chosenIndex = $chosenIdx
        hasExtended = ($screens.Length -gt 1)
        screens = $list
    }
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

function Read-LengthFrame([System.IO.Stream]$Stream, [int]$MaxBytes = 1048576) {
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

function Unprotect-Frame([byte[]]$AesKey, [byte[]]$MacKey, [long]$ExpectedSeq, [byte[]]$FrameBytes) {
    if ($FrameBytes.Length -lt 60) { throw "Encrypted client frame too short" }
    $tagStart = $FrameBytes.Length - 32
    $hmac = New-Object System.Security.Cryptography.HMACSHA256 (,$MacKey)
    $expectedTag = $hmac.ComputeHash($FrameBytes, 0, $tagStart)
    $hmac.Dispose()
    $actualTag = New-Object byte[] 32
    [Array]::Copy($FrameBytes, $tagStart, $actualTag, 0, 32)
    if (-not (Test-ByteArrayEqual $expectedTag $actualTag)) {
        throw "Encrypted client message authentication failed"
    }

    $seqBe = New-Object byte[] 8
    [Array]::Copy($FrameBytes, 0, $seqBe, 0, 8)
    $seq = [System.Net.IPAddress]::NetworkToHostOrder([BitConverter]::ToInt64($seqBe, 0))
    if ($seq -ne $ExpectedSeq) {
        throw "Unexpected client frame seq $seq (expected $ExpectedSeq)"
    }

    $iv = New-Object byte[] 16
    [Array]::Copy($FrameBytes, 8, $iv, 0, 16)
    $lenBe = New-Object byte[] 4
    [Array]::Copy($FrameBytes, 24, $lenBe, 0, 4)
    $cipherLen = [System.Net.IPAddress]::NetworkToHostOrder([BitConverter]::ToInt32($lenBe, 0))
    if ($cipherLen -le 0 -or $cipherLen -ne ($tagStart - 28)) {
        throw "Malformed client ciphertext length"
    }

    $cipher = New-Object byte[] $cipherLen
    [Array]::Copy($FrameBytes, 28, $cipher, 0, $cipherLen)

    $aes = New-Object System.Security.Cryptography.AesManaged
    $aes.KeySize = 256
    $aes.Mode = [System.Security.Cryptography.CipherMode]::CBC
    $aes.Padding = [System.Security.Cryptography.PaddingMode]::PKCS7
    $aes.Key = $AesKey
    $aes.IV = $iv
    $dec = $aes.CreateDecryptor()
    $plain = $dec.TransformFinalBlock($cipher, 0, $cipher.Length)
    $dec.Dispose()
    $aes.Dispose()
    return ,$plain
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
            if ($msg -eq 'A2Z_DROIDHUB_SCREEN_DISCOVER') {
                $dispCount = [System.Windows.Forms.Screen]::AllScreens.Length
                $reply = [System.Text.Encoding]::UTF8.GetBytes("A2Z_SCREEN_HERE|$PcName|$TcpPort|$dispCount")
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

$DispInfo = Get-DisplaySnapshotInfo

Clear-Host
Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host "  A2Z DroidHub — Second Screen Windows Helper" -ForegroundColor Cyan
Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host "  PC Name       : $PcName"
Write-Host "  Local IP(s)   : $($LocalIps -join ', ')"
Write-Host "  TCP Port      : $TcpPort"
Write-Host "  Displays      : $($DispInfo.count) detected"
foreach ($s in $DispInfo.screens) {
    $tag = if ($s.isPrimary) { "Primary" } elseif ($s.isVirtual) { "Virtual Display" } else { "Extended" }
    Write-Host ("    [{0}] {1}x{2} ({3}) {4}" -f $s.index, $s.width, $s.height, $tag, $s.adapter)
}
if (-not $DispInfo.hasExtended) {
    Write-Host ""
    Write-Host "  [NOTE] Only 1 display detected!" -ForegroundColor Yellow
    Write-Host "  To add an EXTENDED virtual monitor, install the MIT-licensed" -ForegroundColor Yellow
    Write-Host "  Virtual Display Driver via Install-Virtual-Display-Driver.bat." -ForegroundColor Yellow
    Write-Host "  Without it, Windows can only mirror your main display." -ForegroundColor Yellow
}
Write-Host ""
Write-Host "  Pairing Code  : $PairingCode" -ForegroundColor Yellow
Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host "Open Second Screen on your phone, enter this pairing code,"
Write-Host "pick Smooth or Sharp quality, and tap Connect."
Write-Host ""

$Listener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Any, $TcpPort)
$Listener.Start()
$FailedAttempts = 0

try {
    while ($true) {
        $Client = $Listener.AcceptTcpClient()
        $Client.NoDelay = $true
        $Client.ReceiveTimeout = 12000
        $Client.SendTimeout = 12000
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
            $reqQuality = ([string]$authObj['quality']).ToUpperInvariant()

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

            $DispInfo = Get-DisplaySnapshotInfo
            $activeIdx = [int]$DispInfo.chosenIndex
            $activeScreen = $DispInfo.screens[$activeIdx]
            $isExtended = [bool]$DispInfo.hasExtended

            $serverSeq = 0L
            $ackPayload = ConvertTo-JsonStr @{
                status = 'ok'
                pcName = $PcName
                displayCount = $DispInfo.count
                activeDisplayIndex = $activeIdx
                activeDisplayName = $activeScreen.name
                displayWidth = $activeScreen.width
                displayHeight = $activeScreen.height
                isExtended = $isExtended
            }
            Write-LengthFrame $Stream (Protect-Frame $aesKey $macKey $serverSeq ([System.Text.Encoding]::UTF8.GetBytes($ackPayload)))
            $serverSeq++

            Write-Host ("[+] Phone connected (Quality={0}, Display=[{1}] {2}x{3}, Extended={4})" -f $reqQuality, $activeIdx, $activeScreen.width, $activeScreen.height, $isExtended) -ForegroundColor Green

            $maxEdge = if ($reqQuality -eq 'SHARP') { 1920 } else { 1280 }
            $jpegQ = if ($reqQuality -eq 'SHARP') { 84L } else { 58L }
            $frameDelayMs = if ($reqQuality -eq 'SHARP') { 34 } else { 20 }
            $clientSeq = 0L

            while ($Client.Connected) {
                # Process any pending encrypted touch/control packets from phone first without blocking video
                while ($Client.Available -ge 4) {
                    $cmdFrame = Read-LengthFrame $Stream 65536
                    $cmdPlain = Unprotect-Frame $aesKey $macKey $clientSeq $cmdFrame
                    $clientSeq++
                    $cmdObj = ConvertFrom-JsonStr ([System.Text.Encoding]::UTF8.GetString($cmdPlain))
                    $cmdType = [string]$cmdObj['cmd']
                    if ($cmdType -eq 'touch') {
                        $action = [string]$cmdObj['action']
                        $nx = [double]$cmdObj['nx']
                        $ny = [double]$cmdObj['ny']
                        $scroll = if ($cmdObj.ContainsKey('scrollDelta')) { [int]$cmdObj['scrollDelta'] } else { 0 }
                        [DroidHubScreenNative]::InjectMouseAction(
                            [int]$activeScreen.left,
                            [int]$activeScreen.top,
                            [int]$activeScreen.width,
                            [int]$activeScreen.height,
                            $action, $nx, $ny, $scroll
                        )
                    } elseif ($cmdType -eq 'quality') {
                        $q = ([string]$cmdObj['quality']).ToUpperInvariant()
                        if ($q -eq 'SHARP') {
                            $maxEdge = 1920; $jpegQ = 84L; $frameDelayMs = 34
                        } else {
                            $maxEdge = 1280; $jpegQ = 58L; $frameDelayMs = 20
                        }
                    }
                }

                [int]$outW = 0
                [int]$outH = 0
                $jpeg = [DroidHubScreenNative]::CaptureDisplayJpeg(
                    [int]$activeScreen.left,
                    [int]$activeScreen.top,
                    [int]$activeScreen.width,
                    [int]$activeScreen.height,
                    $maxEdge,
                    $jpegQ,
                    [ref]$outW,
                    [ref]$outH
                )

                # Binary packet: [0x01][width BE 2B][height BE 2B][isExtended 1B][jpegBytes...]
                $pkt = New-Object byte[] (6 + $jpeg.Length)
                $pkt[0] = 1
                $pkt[1] = [byte](($outW -shr 8) -band 0xFF)
                $pkt[2] = [byte]($outW -band 0xFF)
                $pkt[3] = [byte](($outH -shr 8) -band 0xFF)
                $pkt[4] = [byte]($outH -band 0xFF)
                $pkt[5] = if ($isExtended) { 1 } else { 0 }
                [Array]::Copy($jpeg, 0, $pkt, 6, $jpeg.Length)

                Write-LengthFrame $Stream (Protect-Frame $aesKey $macKey $serverSeq $pkt)
                $serverSeq++
                Start-Sleep -Milliseconds $frameDelayMs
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
