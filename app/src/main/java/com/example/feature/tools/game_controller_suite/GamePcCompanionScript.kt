package com.example.feature.tools.game_controller_suite

/**
 * Self-contained PC & Browser Receiver companion script generator inside `game_controller_suite/`.
 * Zero dependency on any other app module.
 *
 * Supports:
 * - Auto-discovery over UDP 42110 (`_a2zgamepad._udp`)
 * - 16-byte low-latency binary controller stream on UDP 42100 (P1-P4)
 * - Automatic XInput Virtual Xbox 360 Gamepad (via `vgamepad`, if installed) for Steam & installed PC games
 * - Built-in zero-dependency Windows ctypes SendInput (or `pynput` cross-platform) for Browser games
 *   (CrazyGames, Poki, cloud games) + 1v1 Split Keyboard + Air-Mouse aiming!
 */
object GamePcCompanionScript {

    val WINDOWS_ONE_LINER: String =
        "python -c \"import urllib.request; exec(open('a2z_game_receiver.py').read())\""

    fun buildPythonReceiverScript(): String = """
        |#!/usr/bin/env python3
        |\"\"\"
        |A2Z 1v1 Game Controller — Universal PC & Browser Receiver
        |Supports:
        |  1) Installed PC / Steam games (XInput Xbox 360 via 'pip install vgamepad')
        |  2) Browser / CrazyGames / Poki / 1v1 Split Keyboard + Mouse (built-in on Windows, or 'pip install pynput')
        |  3) Up to 4 simultaneous players (P1-P4) over Wi-Fi UDP (port 42100) + Auto-Discovery (port 42110)
        |\"\"\"
        |import os, platform, socket, struct, sys, threading, time
        |
        |UDP_PORT = 42100
        |DISC_PORT = 42110
        |HOST_NAME = socket.gethostname() or "Gaming-PC"
        |
        |# Optional XInput virtual Xbox 360 controllers (pip install vgamepad)
        |vgamepad_mod = None
        |try:
        |    import vgamepad as vg
        |    vgamepad_mod = vg
        |    print("[OK] vgamepad detected -> Native XInput Xbox 360 controllers enabled (Steam/PC games)")
        |except Exception:
        |    print("[INFO] vgamepad not found -> Using Keyboard+Mouse bridge (run 'pip install vgamepad' for Xbox 360 XInput)")
        |
        |# Cross-platform keyboard/mouse fallback (built-in Windows ctypes or pynput)
        |IS_WIN = platform.system().lower().startswith("win")
        |pynput_kb = None
        |pynput_mouse = None
        |if not IS_WIN:
        |    try:
        |        from pynput import keyboard, mouse
        |        pynput_kb = keyboard.Controller()
        |        pynput_mouse = mouse.Controller()
        |    except Exception:
        |        print("[INFO] Run 'pip install pynput' for keyboard/mouse injection on macOS/Linux")
        |
        |if IS_WIN:
        |    import ctypes
        |    user32 = ctypes.windll.user32
        |    VK = {
        |        "W": 0x57, "A": 0x41, "S": 0x53, "D": 0x44, "E": 0x45, "F": 0x46,
        |        "G": 0x47, "M": 0x4D, "Q": 0x51, "R": 0x52, "C": 0x43,
        |        "J": 0x4A, "K": 0x4B, "L": 0x4C, "U": 0x55, "I": 0x49, "O": 0x4F,
        |        "Z": 0x5A, "X": 0x58, "SPACE": 0x20,
        |        "ENTER": 0x0D, "TAB": 0x09, "ESC": 0x1B, "LSHIFT": 0xA0, "RSHIFT": 0xA1, "RCTRL": 0xA3,
        |        "UP": 0x26, "DOWN": 0x28, "LEFT": 0x25, "RIGHT": 0x27, "SLASH": 0xBF,
        |        "VOL_UP": 0xAF, "VOL_DOWN": 0xAE, "MUTE": 0xAD
        |    }
        |    EXTENDED_VK = {0x26, 0x28, 0x25, 0x27, 0xA3, 0x2D, 0x2E, 0x21, 0x22, 0x23, 0x24}
        |    class KEYBDINPUT(ctypes.Structure):
        |        _fields_ = [("wVk", ctypes.c_ushort), ("wScan", ctypes.c_ushort),
        |                    ("dwFlags", ctypes.c_ulong), ("time", ctypes.c_ulong), ("dwExtraInfo", ctypes.c_void_p)]
        |    class MOUSEINPUT(ctypes.Structure):
        |        _fields_ = [("dx", ctypes.c_long), ("dy", ctypes.c_long), ("mouseData", ctypes.c_ulong),
        |                    ("dwFlags", ctypes.c_ulong), ("time", ctypes.c_ulong), ("dwExtraInfo", ctypes.c_void_p)]
        |    class _INPUT_U(ctypes.Union):
        |        _fields_ = [("ki", KEYBDINPUT), ("mi", MOUSEINPUT)]
        |    class INPUT(ctypes.Structure):
        |        _fields_ = [("type", ctypes.c_ulong), ("u", _INPUT_U)]
        |    def send_key(vk, down):
        |        # Hardware scan codes + extended flag ensure WebGL/Unity/DirectInput/CrazyGames accept every key!
        |        scan = user32.MapVirtualKeyW(vk, 0)
        |        flags = 0x0008  # KEYEVENTF_SCANCODE
        |        if vk in EXTENDED_VK:
        |            flags |= 0x0001  # KEYEVENTF_EXTENDEDKEY
        |        if not down:
        |            flags |= 0x0002  # KEYEVENTF_KEYUP
        |        inp = INPUT(type=1, u=_INPUT_U(ki=KEYBDINPUT(wVk=vk, wScan=scan, dwFlags=flags, time=0, dwExtraInfo=0)))
        |        user32.SendInput(1, ctypes.byref(inp), ctypes.sizeof(INPUT))
        |    def send_mouse_move(dx, dy):
        |        if dx == 0 and dy == 0: return
        |        inp = INPUT(type=0, u=_INPUT_U(mi=MOUSEINPUT(dx=dx, dy=dy, mouseData=0, dwFlags=0x0001, time=0, dwExtraInfo=0)))
        |        user32.SendInput(1, ctypes.byref(inp), ctypes.sizeof(INPUT))
        |    def send_mouse_btn(btn, down):
        |        flag = (0x0002 if down else 0x0004) if btn == 1 else (0x0008 if down else 0x0010)
        |        inp = INPUT(type=0, u=_INPUT_U(mi=MOUSEINPUT(dx=0, dy=0, mouseData=0, dwFlags=flag, time=0, dwExtraInfo=0)))
        |        user32.SendInput(1, ctypes.byref(inp), ctypes.sizeof(INPUT))
        |else:
        |    VK = {k: k for k in ["W","A","S","D","E","F","G","M","Q","R","C","J","K","L","U","I","O","Z","X","SPACE","ENTER","TAB","ESC","LSHIFT","RSHIFT","RCTRL","UP","DOWN","LEFT","RIGHT","SLASH","VOL_UP","VOL_DOWN","MUTE"]}
        |    def send_key(vk, down):
        |        if not pynput_kb: return
        |        from pynput.keyboard import Key
        |        m = {"SPACE": Key.space, "ENTER": Key.enter, "TAB": Key.tab, "ESC": Key.esc,
        |             "LSHIFT": Key.shift_l, "RSHIFT": Key.shift_r, "RCTRL": Key.ctrl_r,
        |             "UP": Key.up, "DOWN": Key.down, "LEFT": Key.left, "RIGHT": Key.right, "SLASH": "/"}
        |        k = m.get(vk, vk.lower() if len(vk) == 1 else None)
        |        if k:
        |            pynput_kb.press(k) if down else pynput_kb.release(k)
        |    def send_mouse_move(dx, dy):
        |        if pynput_mouse and (dx or dy): pynput_mouse.move(dx, dy)
        |    def send_mouse_btn(btn, down):
        |        if not pynput_mouse: return
        |        from pynput.mouse import Button
        |        b = Button.left if btn == 1 else Button.right
        |        pynput_mouse.press(b) if down else pynput_mouse.release(b)
        |
        |pads = {}
        |held_keys = set()
        |held_mouse = set()
        |
        |def sync_key(name, active):
        |    vk = VK.get(name)
        |    if not vk: return
        |    if active and name not in held_keys:
        |        held_keys.add(name)
        |        send_key(vk, True)
        |    elif not active and name in held_keys:
        |        held_keys.discard(name)
        |        send_key(vk, False)
        |
        |def sync_mouse(btn, active):
        |    if active and btn not in held_mouse:
        |        held_mouse.add(btn)
        |        send_mouse_btn(btn, True)
        |    elif not active and btn in held_mouse:
        |        held_mouse.discard(btn)
        |        send_mouse_btn(btn, False)
        |
        |def release_all_mouse():
        |    for b in list(held_mouse):
        |        sync_mouse(b, False)
        |
        |def release_all_keys():
        |    for k in list(held_keys):
        |        sync_key(k, False)
        |
        |def get_pad(slot):
        |    if vgamepad_mod is None: return None
        |    if slot not in pads:
        |        pads[slot] = vgamepad_mod.VX360Gamepad()
        |        print(f"[P{slot}] Virtual Xbox 360 Controller online")
        |    return pads[slot]
        |
        |def get_local_ip():
        |    try:
        |        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        |        s.connect(("8.8.8.8", 80))
        |        ip = s.getsockname()[0]
        |        s.close()
        |        return ip
        |    except Exception:
        |        return "127.0.0.1"
        |
        |def discovery_loop():
        |    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        |    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        |    sock.bind(("", DISC_PORT))
        |    while True:
        |        data, addr = sock.recvfrom(512)
        |        if data.decode("utf-8", "ignore").startswith("A2Z_GAMECTRL_DISCOVER"):
        |            reply = f"A2Z_GAMECTRL_HOST|{HOST_NAME}|{get_local_ip()}|{UDP_PORT}|{UDP_PORT+1}|PC"
        |            sock.sendto(reply.encode("utf-8"), addr)
        |
        |threading.Thread(target=discovery_loop, daemon=True).start()
        |
        |sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        |sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        |sock.bind(("", UDP_PORT))
        |local_ip = get_local_ip()
        |from urllib.parse import quote
        |pair_uri = f"a2zgame://join?host={local_ip}&port={UDP_PORT}&pc={local_ip}&pcPort={UDP_PORT}&room={quote(HOST_NAME)}"
        |print(f"A2Z 1v1 Game Receiver ready on {local_ip}:{UDP_PORT} ({HOST_NAME})")
        |print(f"Quick-Pair URI: {pair_uri}")
        |try:
        |    import qrcode
        |    qr = qrcode.QRCode(border=1)
        |    qr.add_data(pair_uri)
        |    qr.print_ascii(invert=True)
        |except Exception:
        |    print("Tip: Tap Scan in Wi-Fi UDP or run 'pip install qrcode' to show a scannable QR here.")
        |
        |BTN_MAP = [
        |    (1<<0, "A"), (1<<1, "B"), (1<<2, "X"), (1<<3, "Y"),
        |    (1<<4, "LB"), (1<<5, "RB"), (1<<6, "BACK"), (1<<7, "GUIDE"),
        |    (1<<8, "START"), (1<<9, "L3"), (1<<10, "R3"),
        |    (1<<11, "UP"), (1<<12, "DOWN"), (1<<13, "LEFT"), (1<<14, "RIGHT"),
        |]
        |
        |active_genre = "WEB"
        |
        |while True:
        |    data, addr = sock.recvfrom(1024)
        |    if data.startswith(b"A2Z_PING|"):
        |        sock.sendto(b"A2Z_PONG|" + data[9:], addr)
        |        continue
        |    if data.startswith(b"A2Z_MODE|"):
        |        new_mode = data[9:].decode("utf-8", "ignore").strip().upper()
        |        if new_mode in ("PAD", "RACE", "FIGHT", "WEB", "FPS", "TV"):
        |            active_genre = new_mode
        |            release_all_keys()
        |            release_all_mouse()
        |            print(f"[MODE] Switched to {active_genre}")
        |        continue
        |    if data.startswith(b"A2Z_UTIL|"):
        |        cmd = data[9:].decode("utf-8", "ignore").strip()
        |        if cmd in ("VOL_UP", "VOL_DOWN"):
        |            send_key(VK[cmd], True); send_key(VK[cmd], False)
        |        elif cmd == "MIC_MUTE":
        |            send_key(VK["MUTE"], True); send_key(VK["MUTE"], False)
        |        continue
        |    if len(data) != 16 or data[0] != 0xA2 or data[1] != 0x47:
        |        continue
        |
        |    flags_slot = data[2]
        |    slot = max(1, min(4, flags_slot & 0x0F))
        |    split_mode = (flags_slot & 0x10) != 0
        |    mouse_mode = (flags_slot & 0x20) != 0
        |    keymap_mode = (flags_slot & 0x40) != 0
        |    mask, lx, ly, rx, ry, lt, rt = struct.unpack("<HhhhhBB", data[4:16])
        |
        |    if split_mode:
        |        release_all_mouse()
        |        if slot == 2:
        |            sync_key("UP", ly < -8500 or rt > 40 or (mask & (1<<11)) != 0)
        |            sync_key("DOWN", ly > 8500 or lt > 40 or (mask & (1<<12)) != 0)
        |            sync_key("LEFT", lx < -8500 or (mask & (1<<13)) != 0)
        |            sync_key("RIGHT", lx > 8500 or (mask & (1<<14)) != 0)
        |            sync_key("ENTER", (mask & (1<<0)) != 0)
        |            sync_key("RSHIFT", (mask & (1<<1)) != 0)
        |            sync_key("RCTRL", (mask & (1<<2)) != 0)
        |            sync_key("M", (mask & (1<<3)) != 0)
        |        else:
        |            sync_key("W", ly < -8500 or rt > 40 or (mask & (1<<11)) != 0)
        |            sync_key("S", ly > 8500 or lt > 40 or (mask & (1<<12)) != 0)
        |            sync_key("A", lx < -8500 or (mask & (1<<13)) != 0)
        |            sync_key("D", lx > 8500 or (mask & (1<<14)) != 0)
        |            sync_key("SPACE", (mask & (1<<0)) != 0)
        |            sync_key("F", (mask & (1<<1)) != 0)
        |            sync_key("G", (mask & (1<<2)) != 0)
        |            sync_key("E", (mask & (1<<3)) != 0)
        |            sync_key("LSHIFT", (mask & (1<<5)) != 0)
        |        continue
        |
        |    if keymap_mode or mouse_mode:
        |        if mouse_mode:
        |            send_mouse_move(int(rx / 1800), int(ry / 1800))
        |            sync_mouse(1, rt > 40)
        |            sync_mouse(2, lt > 40)
        |        else:
        |            release_all_mouse()
        |
        |        if keymap_mode:
        |            if mouse_mode:
        |                # Explicit FPS / Mouse Look browser mode
        |                sync_key("W", ly < -8500 or (mask & (1<<11)) != 0)
        |                sync_key("S", ly > 8500 or (mask & (1<<12)) != 0)
        |                sync_key("A", lx < -8500 or (mask & (1<<13)) != 0)
        |                sync_key("D", lx > 8500 or (mask & (1<<14)) != 0)
        |                sync_key("SPACE", (mask & (1<<0)) != 0)
        |                sync_key("Q", (mask & (1<<1)) != 0)
        |                sync_key("E", (mask & (1<<2)) != 0)
        |                sync_key("LSHIFT", (mask & (1<<3)) != 0)
        |                sync_key("R", (mask & (1<<4)) != 0)
        |                sync_key("F", (mask & (1<<5)) != 0)
        |            elif active_genre == "FIGHT":
        |                # Arcade Fighting Browser Mode (WASD + Arrows + J/K/L/U/I/O)
        |                up = ly < -7500 or (mask & (1<<11)) != 0
        |                down = ly > 7500 or (mask & (1<<12)) != 0
        |                left = lx < -7500 or (mask & (1<<13)) != 0
        |                right = lx > 7500 or (mask & (1<<14)) != 0
        |                sync_key("W", up); sync_key("UP", up)
        |                sync_key("S", down); sync_key("DOWN", down)
        |                sync_key("A", left); sync_key("LEFT", left)
        |                sync_key("D", right); sync_key("RIGHT", right)
        |                sync_key("J", (mask & (1<<2)) != 0)   # LP (X)
        |                sync_key("K", (mask & (1<<3)) != 0)   # HP (Y)
        |                sync_key("L", (mask & (1<<5)) != 0)   # SP (RB)
        |                sync_key("U", (mask & (1<<0)) != 0)   # LK (A)
        |                sync_key("I", (mask & (1<<1)) != 0)   # HK (B)
        |                sync_key("O", (mask & (1<<4)) != 0)   # BLK (LB)
        |                sync_key("SPACE", rt > 35)
        |                sync_key("LSHIFT", lt > 35)
        |                sync_key("TAB", (mask & (1<<6)) != 0)
        |                sync_key("ESC", (mask & (1<<8)) != 0)
        |            else:
        |                # CrazyGames Racing / Universal Browser Driving (WASD + Arrows simultaneously!)
        |                gas = rt > 30 or ly < -7500 or (mask & (1<<11)) != 0
        |                brake = lt > 30 or ly > 7500 or (mask & (1<<12)) != 0
        |                steer_l = lx < -6500 or (mask & (1<<13)) != 0
        |                steer_r = lx > 6500 or (mask & (1<<14)) != 0
        |                sync_key("W", gas); sync_key("UP", gas)
        |                sync_key("S", brake); sync_key("DOWN", brake)
        |                sync_key("A", steer_l); sync_key("LEFT", steer_l)
        |                sync_key("D", steer_r); sync_key("RIGHT", steer_r)
        |                sync_key("SPACE", (mask & (1<<0)) != 0)
        |                sync_key("R", (mask & (1<<1)) != 0)
        |                sync_key("E", (mask & (1<<2)) != 0)
        |                sync_key("LSHIFT", (mask & (1<<3)) != 0)
        |                sync_key("Q", (mask & (1<<4)) != 0)
        |                sync_key("C", (mask & (1<<5)) != 0)
        |                sync_key("TAB", (mask & (1<<6)) != 0)
        |                sync_key("ESC", (mask & (1<<8)) != 0)
        |        continue
        |
        |    release_all_mouse()
        |    pad = get_pad(slot)
        |    if pad is not None:
        |        release_all_keys()
        |        vg_btns = {
        |            1<<0: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_A,
        |            1<<1: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_B,
        |            1<<2: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_X,
        |            1<<3: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_Y,
        |            1<<4: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_LEFT_SHOULDER,
        |            1<<5: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_RIGHT_SHOULDER,
        |            1<<6: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_BACK,
        |            1<<7: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_GUIDE,
        |            1<<8: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_START,
        |            1<<9: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_LEFT_THUMB,
        |            1<<10: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_RIGHT_THUMB,
        |            1<<11: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_UP,
        |            1<<12: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_DOWN,
        |            1<<13: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_LEFT,
        |            1<<14: vgamepad_mod.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_RIGHT,
        |        }
        |        for bit, btn in vg_btns.items():
        |            pad.press_button(btn) if (mask & bit) else pad.release_button(btn)
        |        pad.left_joystick(x_value=lx, y_value=-ly)
        |        pad.right_joystick(x_value=rx, y_value=-ry)
        |        pad.left_trigger(value=lt)
        |        pad.right_trigger(value=rt)
        |        pad.update()
        |    else:
        |        # Fallback keyboard mode if vgamepad not installed (WASD + Arrows + RT Gas / LT Brake)
        |        gas = rt > 35 or ly < -8500 or (mask & (1<<11)) != 0
        |        brake = lt > 35 or ly > 8500 or (mask & (1<<12)) != 0
        |        steer_l = lx < -7500 or (mask & (1<<13)) != 0
        |        steer_r = lx > 7500 or (mask & (1<<14)) != 0
        |        sync_key("W", gas); sync_key("UP", gas)
        |        sync_key("S", brake); sync_key("DOWN", brake)
        |        sync_key("A", steer_l); sync_key("LEFT", steer_l)
        |        sync_key("D", steer_r); sync_key("RIGHT", steer_r)
        |        sync_key("SPACE", (mask & (1<<0)) != 0)
        |        sync_key("R", (mask & (1<<1)) != 0)
        |        sync_key("E", (mask & (1<<2)) != 0)
        |        sync_key("LSHIFT", (mask & (1<<3)) != 0)
        |""".trimMargin()
}
