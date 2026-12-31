$ErrorActionPreference = 'Stop'
$tcpPort = __TCP_PORT__
$udpPort = __UDP_PORT__
$discPort = __DISC_PORT__
$maxPhones = 5
$pinDir = Join-Path $env:LOCALAPPDATA "A2Z_DroidHub"
$pinFile = Join-Path $pinDir "pc_pin.txt"
$pin = $null
if (-not ($env:DROIDHUB_NEW_PIN -eq "1") -and (Test-Path $pinFile)) {
  $savedPin = (Get-Content $pinFile -ErrorAction SilentlyContinue | Select-Object -First 1).Trim()
  if ($savedPin -match '^\d{4}$') { $pin = $savedPin }
}
if (-not $pin) {
  $pin = "{0:D4}" -f (Get-Random -Minimum 1000 -Maximum 9999)
  try {
    New-Item -ItemType Directory -Path $pinDir -Force | Out-Null
    Set-Content -Path $pinFile -Value $pin -Encoding ASCII
  } catch {}
}
$pcName = $env:COMPUTERNAME

Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class DroidHubNative {
    [DllImport("user32.dll")] public static extern void mouse_event(uint dwFlags, int dx, int dy, int dwData, UIntPtr dwExtraInfo);
    [DllImport("user32.dll")] public static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);
    [DllImport("user32.dll")] public static extern uint MapVirtualKey(uint uCode, uint uMapType);
    public const uint MOUSEEVENTF_MOVE = 0x0001;
    public const uint MOUSEEVENTF_LEFTDOWN = 0x0002;
    public const uint MOUSEEVENTF_LEFTUP = 0x0004;
    public const uint MOUSEEVENTF_RIGHTDOWN = 0x0008;
    public const uint MOUSEEVENTF_RIGHTUP = 0x0010;
    public const uint MOUSEEVENTF_MIDDLEDOWN = 0x0020;
    public const uint MOUSEEVENTF_MIDDLEUP = 0x0040;
    public const uint MOUSEEVENTF_WHEEL = 0x0800;
    public const uint KEYEVENTF_EXTENDEDKEY = 0x0001;
    public const uint KEYEVENTF_KEYUP = 0x0002;
}
"@

$hidToVk = @{
  0x04=0x41;0x05=0x42;0x06=0x43;0x07=0x44;0x08=0x45;0x09=0x46;0x0A=0x47;0x0B=0x48;0x0C=0x49;0x0D=0x4A;
  0x0E=0x4B;0x0F=0x4C;0x10=0x4D;0x11=0x4E;0x12=0x4F;0x13=0x50;0x14=0x51;0x15=0x52;0x16=0x53;0x17=0x54;
  0x18=0x55;0x19=0x56;0x1A=0x57;0x1B=0x58;0x1C=0x59;0x1D=0x5A;
  0x1E=0x31;0x1F=0x32;0x20=0x33;0x21=0x34;0x22=0x35;0x23=0x36;0x24=0x37;0x25=0x38;0x26=0x39;0x27=0x30;
  0x28=0x0D;0x29=0x1B;0x2A=0x08;0x2B=0x09;0x2C=0x20;
  0x2D=0xBD;0x2E=0xBB;0x2F=0xDB;0x30=0xDD;0x31=0xDC;0x33=0xBA;0x34=0xDE;0x35=0xC0;0x36=0xBC;0x37=0xBE;0x38=0xBF;
  0x39=0x14;
  0x3A=0x70;0x3B=0x71;0x3C=0x72;0x3D=0x73;0x3E=0x74;0x3F=0x75;0x40=0x76;0x41=0x77;0x42=0x78;0x43=0x79;0x44=0x7A;0x45=0x7B;
  0x46=0x2C;0x49=0x2D;0x4A=0x24;0x4B=0x21;0x4C=0x2E;0x4D=0x23;0x4E=0x22;
  0x4F=0x27;0x50=0x25;0x51=0x28;0x52=0x26;
  0x53=0x90;0x54=0x6F;0x55=0x6A;0x56=0x6D;0x57=0x6B;0x58=0x0D;
  0x59=0x61;0x5A=0x62;0x5B=0x63;0x5C=0x64;0x5D=0x65;0x5E=0x66;0x5F=0x67;0x60=0x68;0x61=0x69;0x62=0x60;0x63=0x6E
}
$extendedVks = @(0x21,0x22,0x23,0x24,0x25,0x26,0x27,0x28,0x2C,0x2D,0x2E,0x5B,0x5C,0x6F)
$consumerToVk = @{
  0x00B5=0xB0; 0x00B6=0xB1; 0x00B7=0xB2; 0x00CD=0xB3;
  0x00E2=0xAD; 0x00E9=0xAF; 0x00EA=0xAE; 0x0192=0xB7
}

$shared = [hashtable]::Synchronized(@{
  Tokens = [System.Collections.Concurrent.ConcurrentDictionary[string,object]]::new()
  Swarm = [System.Collections.Concurrent.ConcurrentDictionary[string,object]]::new()
  Buttons = [System.Collections.Concurrent.ConcurrentDictionary[string,int]]::new()
  Running = $true
  MaxPhones = $maxPhones
  Pin = $pin
  PcName = $pcName
  TcpPort = $tcpPort
  UdpPort = $udpPort
  DiscPort = $discPort
})

Write-Host ""
Write-Host "===============================================" -ForegroundColor Cyan
Write-Host "  A2Z DroidHub Ultra-Fast Swarm PC Receiver" -ForegroundColor Cyan
Write-Host "===============================================" -ForegroundColor Cyan
Write-Host "  PC Name : $pcName"
Write-Host "  PIN     : $pin (saved for auto-reconnect)" -ForegroundColor Green
Write-Host "  Swarm   : Up to $maxPhones phones synced simultaneously"
Write-Host "  Local IP(s) & Quick Pair URIs:"
$encName = [System.Uri]::EscapeDataString($pcName)
Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
  Where-Object { $_.IPAddress -match '^(192\.168\.|10\.|172\.(1[6-9]|2[0-9]|3[01])\.)' } |
  ForEach-Object {
    $ip = $_.IPAddress
    Write-Host "    - $ip ($($_.InterfaceAlias))" -ForegroundColor Yellow
    Write-Host "      a2zpc://connect?host=$ip&pin=$pin&tcp=$tcpPort&udp=$udpPort&name=$encName" -ForegroundColor DarkCyan
  }
Write-Host "  Keep this window open. Press Ctrl+C to stop."
Write-Host "===============================================" -ForegroundColor Cyan
Write-Host ""

# UDP Discovery Responder
$discJob = [PowerShell]::Create()
$discJob.AddScript({
  param($state)
  $udp = New-Object System.Net.Sockets.UdpClient($state.DiscPort)
  $ep = New-Object System.Net.IPEndPoint([System.Net.IPAddress]::Any, 0)
  while ($state.Running) {
    try {
      $data = $udp.Receive([ref]$ep)
      $msg = [System.Text.Encoding]::ASCII.GetString($data).Trim()
      if ($msg -eq 'DROIDHUB_PC_DISCOVER') {
        $reply = [System.Text.Encoding]::ASCII.GetBytes("DROIDHUB_PC_HOST|$($state.PcName)|$($state.TcpPort)|$($state.UdpPort)")
        [void]$udp.Send($reply, $reply.Length, $ep)
      }
    } catch { break }
  }
  $udp.Close()
}).AddArgument($shared)
[void]$discJob.BeginInvoke()

# Ultra-fast UDP Mouse & Scroll Listener (honors per-phone pause and counts live events)
$mouseJob = [PowerShell]::Create()
$mouseJob.AddScript({
  param($state)
  $udp = New-Object System.Net.Sockets.UdpClient($state.UdpPort)
  $udp.Client.ReceiveBufferSize = 131072
  $ep = New-Object System.Net.IPEndPoint([System.Net.IPAddress]::Any, 0)
  while ($state.Running) {
    try {
      $data = $udp.Receive([ref]$ep)
      $msg = [System.Text.Encoding]::ASCII.GetString($data).Trim()
      if (-not $msg.StartsWith('M|')) { continue }
      $p = $msg.Split('|')
      if ($p.Length -lt 6) { continue }
      $tok = $p[1]
      $entry = $null
      if (-not $state.Tokens.TryGetValue($tok, [ref]$entry)) { continue }
      if ($entry.Paused -or $entry.Kick) { continue }
      $btn = [int]$p[2]; $dx = [int]$p[3]; $dy = [int]$p[4]; $wh = [int]$p[5]
      if ($dx -lt -127) { $dx = -127 }; if ($dx -gt 127) { $dx = 127 }
      if ($dy -lt -127) { $dy = -127 }; if ($dy -gt 127) { $dy = 127 }
      if ($wh -lt -127) { $wh = -127 }; if ($wh -gt 127) { $wh = 127 }
      $prevBtn = 0; [void]$state.Buttons.TryGetValue($tok, [ref]$prevBtn)
      if ($dx -ne 0 -or $dy -ne 0) {
        [DroidHubNative]::mouse_event([DroidHubNative]::MOUSEEVENTF_MOVE, $dx, $dy, 0, [UIntPtr]::Zero)
      }
      if ((($btn -band 1) -ne 0) -and (($prevBtn -band 1) -eq 0)) { [DroidHubNative]::mouse_event([DroidHubNative]::MOUSEEVENTF_LEFTDOWN, 0, 0, 0, [UIntPtr]::Zero) }
      if ((($btn -band 1) -eq 0) -and (($prevBtn -band 1) -ne 0)) { [DroidHubNative]::mouse_event([DroidHubNative]::MOUSEEVENTF_LEFTUP, 0, 0, 0, [UIntPtr]::Zero) }
      if ((($btn -band 2) -ne 0) -and (($prevBtn -band 2) -eq 0)) { [DroidHubNative]::mouse_event([DroidHubNative]::MOUSEEVENTF_RIGHTDOWN, 0, 0, 0, [UIntPtr]::Zero) }
      if ((($btn -band 2) -eq 0) -and (($prevBtn -band 2) -ne 0)) { [DroidHubNative]::mouse_event([DroidHubNative]::MOUSEEVENTF_RIGHTUP, 0, 0, 0, [UIntPtr]::Zero) }
      if ((($btn -band 4) -ne 0) -and (($prevBtn -band 4) -eq 0)) { [DroidHubNative]::mouse_event([DroidHubNative]::MOUSEEVENTF_MIDDLEDOWN, 0, 0, 0, [UIntPtr]::Zero) }
      if ((($btn -band 4) -eq 0) -and (($prevBtn -band 4) -ne 0)) { [DroidHubNative]::mouse_event([DroidHubNative]::MOUSEEVENTF_MIDDLEUP, 0, 0, 0, [UIntPtr]::Zero) }
      if ($wh -ne 0) {
        [DroidHubNative]::mouse_event([DroidHubNative]::MOUSEEVENTF_WHEEL, 0, 0, $wh * 40, [UIntPtr]::Zero)
      }
      $state.Buttons[$tok] = $btn
      $entry.Events = [long]$entry.Events + 1
    } catch { }
  }
  $udp.Close()
}).AddArgument($shared)
[void]$mouseJob.BeginInvoke()

# Reliable TCP_NODELAY Multi-Phone Swarm Listener (max 5 phones)
$listener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Any, $tcpPort)
$listener.Start()
$clients = New-Object System.Collections.Generic.List[object]

try {
  while ($shared.Running) {
    if ($listener.Pending()) {
      $client = $listener.AcceptTcpClient()
      $client.NoDelay = $true
      $client.ReceiveTimeout = 60000
      $ps = [PowerShell]::Create()
      $ps.AddScript({
        param($tcp, $state, $hidMap, $extVks, $mediaMap)
        function KeyEvt([int]$vk, [bool]$down) {
          $fl = 0
          if ($extVks -contains $vk) { $fl = $fl -bor [DroidHubNative]::KEYEVENTF_EXTENDEDKEY }
          if (-not $down) { $fl = $fl -bor [DroidHubNative]::KEYEVENTF_KEYUP }
          $sc = [byte]([DroidHubNative]::MapVirtualKey([uint32]$vk, 0) -band 0xFF)
          [DroidHubNative]::keybd_event([byte]$vk, $sc, [uint32]$fl, [UIntPtr]::Zero)
        }
        function SendSwarmSnapshot($targetEntry) {
          $nowSec = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
          $parts = @()
          foreach ($kv in $state.Swarm.GetEnumerator()) {
            $e = $kv.Value
            $age = [Math]::Max(0, $nowSec - [long]$e.JoinedSec)
            $pFlag = if ($e.Paused) { '1' } else { '0' }
            $selfFlag = if ($e.Id -eq $targetEntry.Id) { '1' } else { '0' }
            $parts += "$($e.Id)~$($e.Name)~$($e.Ip)~$pFlag~$($e.Events)~$($e.LatencyMs)~$age~$selfFlag"
          }
          $msg = "SWARM|$($state.MaxPhones)|" + ($parts -join ';')
          try {
            $lock = $targetEntry.WriteLock
            [System.Threading.Monitor]::Enter($lock)
            try { $targetEntry.Writer.WriteLine($msg) } finally { [System.Threading.Monitor]::Exit($lock) }
          } catch {}
        }
        function BroadcastSwarm() {
          foreach ($kv in $state.Swarm.GetEnumerator()) {
            SendSwarmSnapshot $kv.Value
          }
        }
        function BroadcastRaw([string]$rawLine) {
          foreach ($kv in $state.Swarm.GetEnumerator()) {
            $e = $kv.Value
            try {
              [System.Threading.Monitor]::Enter($e.WriteLock)
              try { $e.Writer.WriteLine($rawLine) } finally { [System.Threading.Monitor]::Exit($e.WriteLock) }
            } catch {}
          }
        }
        function ReleaseHeld([ref]$pMod, [ref]$pKeys, [ref]$pMedia, $hMap, $mMap) {
          foreach ($ok in $pKeys.Value) { if ($hMap.ContainsKey($ok)) { KeyEvt $hMap[$ok] $false } }
          $modMap = @(
            @{b=1; vk=0xA2}, @{b=2; vk=0xA0}, @{b=4; vk=0xA4}, @{b=8; vk=0x5B},
            @{b=16; vk=0xA3}, @{b=32; vk=0xA1}, @{b=64; vk=0xA5}, @{b=128; vk=0x5C}
          )
          foreach ($m in $modMap) { if (($pMod.Value -band $m.b) -ne 0) { KeyEvt $m.vk $false } }
          if ($pMedia.Value -ne 0 -and $mMap.ContainsKey($pMedia.Value)) { KeyEvt $mMap[$pMedia.Value] $false }
          $pMod.Value = 0
          $pKeys.Value = @()
          $pMedia.Value = 0
        }

        $stream = $tcp.GetStream()
        $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::ASCII)
        $writer = New-Object System.IO.StreamWriter($stream, [System.Text.Encoding]::ASCII)
        $writer.AutoFlush = $true
        $token = $null
        $entry = $null
        $phone = 'Phone'
        $prevMod = 0
        $prevKeys = @()
        $prevMedia = 0
        try {
          $hello = $reader.ReadLine()
          if (-not $hello -or -not $hello.StartsWith('HELLO|')) { $writer.WriteLine('AUTH_FAIL|BAD_HELLO'); return }
          $hp = $hello.Split('|')
          if ($hp.Length -lt 2 -or $hp[1].Trim() -ne $state.Pin) { $writer.WriteLine('AUTH_FAIL|BAD_PIN'); return }
          if ($state.Swarm.Count -ge $state.MaxPhones) { $writer.WriteLine('AUTH_FAIL|SWARM_FULL'); return }
          if ($hp.Length -ge 3 -and $hp[2].Trim()) {
            $phone = ($hp[2].Trim() -replace '[|~;]', ' ')
            if ($phone.Length -gt 24) { $phone = $phone.Substring(0, 24) }
          }
          $remoteIp = 'local'
          try { $remoteIp = $tcp.Client.RemoteEndPoint.Address.ToString() } catch {}
          $token = [guid]::NewGuid().ToString('N').Substring(0, 16)
          $shortId = [guid]::NewGuid().ToString('N').Substring(0, 8)
          $entry = [hashtable]::Synchronized(@{
            Id = $shortId
            Name = $phone
            Ip = $remoteIp
            Paused = $false
            Kick = $false
            Events = [long]0
            LatencyMs = -1
            JoinedSec = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
            Writer = $writer
            WriteLock = [object]::new()
            Tcp = $tcp
          })
          $state.Tokens[$token] = $entry
          $state.Swarm[$shortId] = $entry
          $state.Buttons[$token] = 0
          [System.Threading.Monitor]::Enter($entry.WriteLock)
          try { $writer.WriteLine("AUTH_OK|$($state.PcName)|$token") } finally { [System.Threading.Monitor]::Exit($entry.WriteLock) }
          Write-Host "[+] Connected: $phone [$remoteIp] ($($state.Swarm.Count)/$($state.MaxPhones))" -ForegroundColor Green
          BroadcastSwarm

          while ($state.Running -and $tcp.Connected -and -not $entry.Kick) {
            $line = $reader.ReadLine()
            if ($null -eq $line -or $entry.Kick) { break }
            if ($line.StartsWith('P|')) {
              [System.Threading.Monitor]::Enter($entry.WriteLock)
              try { $writer.WriteLine($line.Replace('P|', 'Q|')) } finally { [System.Threading.Monitor]::Exit($entry.WriteLock) }
              continue
            }
            if ($line.StartsWith('R|')) {
              $ms = -1
              if ([int]::TryParse($line.Substring(2).Trim(), [ref]$ms) -and $ms -ge 0 -and $ms -le 9999) {
                $entry.LatencyMs = $ms
              }
              continue
            }
            if ($line -eq 'SWARM_LIST') {
              SendSwarmSnapshot $entry
              continue
            }
            if ($line.StartsWith('SWARM_PAUSE|')) {
              $sp = $line.Split('|')
              if ($sp.Length -ge 3) {
                $target = $null
                if ($state.Swarm.TryGetValue($sp[1].Trim(), [ref]$target)) {
                  $target.Paused = ($sp[2].Trim() -eq '1')
                  BroadcastSwarm
                }
              }
              continue
            }
            if ($line.StartsWith('SWARM_PAUSE_ALL|')) {
              $flag = ($line.Split('|')[1].Trim() -eq '1')
              foreach ($kv in $state.Swarm.GetEnumerator()) { $kv.Value.Paused = $flag }
              BroadcastSwarm
              continue
            }
            if ($line.StartsWith('SWARM_KICK|')) {
              $targetId = $line.Split('|')[1].Trim()
              $target = $null
              if ($state.Swarm.TryGetValue($targetId, [ref]$target)) {
                $target.Kick = $true
                try { $target.Tcp.Close() } catch {}
              }
              continue
            }
            if ($line.StartsWith('SWARM_SYNC_PULSE|')) {
              $lbl = ($line.Substring(17) -replace '[|~;]', ' ').Trim()
              if ($lbl.Length -gt 24) { $lbl = $lbl.Substring(0, 24) }
              $ts = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
              BroadcastRaw "SYNC|$lbl|$($entry.Name)|$ts"
              continue
            }
            if ($entry.Paused) {
              if ($prevMod -ne 0 -or $prevKeys.Count -gt 0 -or $prevMedia -ne 0) {
                ReleaseHeld ([ref]$prevMod) ([ref]$prevKeys) ([ref]$prevMedia) $hidMap $mediaMap
              }
              continue
            }
            if ($line.StartsWith('K|')) {
              $kp = $line.Split('|')
              if ($kp.Length -lt 3) { continue }
              $mod = [int]$kp[1]
              $keys = @()
              if ($kp[2].Trim()) {
                foreach ($ks in $kp[2].Split(',')) {
                  $v = 0; if ([int]::TryParse($ks, [ref]$v) -and $hidMap.ContainsKey($v)) { $keys += $v }
                }
              }
              $modMap = @(
                @{b=1; vk=0xA2}, @{b=2; vk=0xA0}, @{b=4; vk=0xA4}, @{b=8; vk=0x5B},
                @{b=16; vk=0xA3}, @{b=32; vk=0xA1}, @{b=64; vk=0xA5}, @{b=128; vk=0x5C}
              )
              foreach ($m in $modMap) {
                $was = ($prevMod -band $m.b) -ne 0
                $now = ($mod -band $m.b) -ne 0
                if ($now -and -not $was) { KeyEvt $m.vk $true }
                elseif (-not $now -and $was) { KeyEvt $m.vk $false }
              }
              foreach ($ok in $prevKeys) { if ($keys -notcontains $ok) { KeyEvt $hidMap[$ok] $false } }
              foreach ($nk in $keys) { if ($prevKeys -notcontains $nk) { KeyEvt $hidMap[$nk] $true } }
              $prevMod = $mod
              $prevKeys = $keys
              $entry.Events = [long]$entry.Events + 1
              continue
            }
            if ($line.StartsWith('C|')) {
              $cp = $line.Split('|')
              $usage = 0
              if ($cp.Length -ge 2) { [void][int]::TryParse($cp[1], [ref]$usage) }
              if ($prevMedia -ne 0 -and $mediaMap.ContainsKey($prevMedia) -and $usage -ne $prevMedia) {
                KeyEvt $mediaMap[$prevMedia] $false
              }
              if ($usage -ne 0 -and $mediaMap.ContainsKey($usage) -and $usage -ne $prevMedia) {
                KeyEvt $mediaMap[$usage] $true
              }
              $prevMedia = $usage
              $entry.Events = [long]$entry.Events + 1
              continue
            }
            if ($line -eq 'BYE') { break }
          }
        } catch {
        } finally {
          ReleaseHeld ([ref]$prevMod) ([ref]$prevKeys) ([ref]$prevMedia) $hidMap $mediaMap
          if ($token) {
            $tmp = $null; [void]$state.Tokens.TryRemove($token, [ref]$tmp)
            $tmpB = 0; [void]$state.Buttons.TryRemove($token, [ref]$tmpB)
          }
          if ($entry) {
            $tmpS = $null; [void]$state.Swarm.TryRemove($entry.Id, [ref]$tmpS)
            Write-Host "[-] Disconnected: $phone ($($state.Swarm.Count)/$($state.MaxPhones))" -ForegroundColor DarkGray
            BroadcastSwarm
          }
          try { $tcp.Close() } catch {}
        }
      }).AddArgument($client).AddArgument($shared).AddArgument($hidToVk).AddArgument($extendedVks).AddArgument($consumerToVk)
      [void]$clients.Add(@{ Ps = $ps; Handle = $ps.BeginInvoke() })
    } else {
      Start-Sleep -Milliseconds 15
    }
  }
} finally {
  $shared.Running = $false
  $listener.Stop()
  $discJob.Dispose()
  $mouseJob.Dispose()
  foreach ($c in $clients) { try { $c.Ps.Dispose() } catch {} }
}
