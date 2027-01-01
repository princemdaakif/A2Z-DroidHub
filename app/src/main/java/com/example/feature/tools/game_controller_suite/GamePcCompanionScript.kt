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
        |slot_keys = {}
        |slot_mouse = {}
        |slot_last_seen = {}
        |addr_to_slot = {}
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
        |def prune_stale_slots(now):
        |    stale = [s for s, ts in list(slot_last_seen.items()) if now - ts > 8.0]
        |    for s in stale:
        |        slot_last_seen.pop(s, None)
        |        slot_keys.pop(s, None)
        |        slot_mouse.pop(s, None)
        |        for ip, mapped in list(addr_to_slot.items()):
        |            if mapped == s:
        |                addr_to_slot.pop(ip, None)
        |
        |def resolve_player_slot(sender_ip, requested_slot, now):
        |    prune_stale_slots(now)
        |    if requested_slot >= 2:
        |        addr_to_slot[sender_ip] = requested_slot
        |        slot_last_seen[requested_slot] = now
        |        return requested_slot
        |    existing = addr_to_slot.get(sender_ip)
        |    if existing is not None:
        |        slot_last_seen[existing] = now
        |        return existing
        |    used = set(slot_last_seen.keys())
        |    assigned = 1 if 1 not in used else next((c for c in (2, 3, 4) if c not in used), 2)
        |    addr_to_slot[sender_ip] = assigned
        |    slot_last_seen[assigned] = now
        |    if assigned != requested_slot:
        |        print(f"[MULTI] Auto-assigned {sender_ip} -> Player {assigned} (preventing P1 collision)")
        |    return assigned
        |
        |def apply_slot_keys(slot, desired, now):
        |    slot_keys[slot] = set(desired)
        |    slot_last_seen[slot] = now
        |    union_keys = set()
        |    for s, ks in list(slot_keys.items()):
        |        if now - slot_last_seen.get(s, now) > 8.0 and s != slot:
        |            slot_keys.pop(s, None)
        |            continue
        |        union_keys.update(ks)
        |    for k in list(held_keys - union_keys):
        |        sync_key(k, False)
        |    for k in list(union_keys - held_keys):
        |        sync_key(k, True)
        |
        |def apply_slot_mouse(slot, desired, now):
        |    slot_mouse[slot] = set(desired)
        |    slot_last_seen[slot] = now
        |    union_m = set()
        |    for s, ms in list(slot_mouse.items()):
        |        if now - slot_last_seen.get(s, now) > 8.0 and s != slot:
        |            slot_mouse.pop(s, None)
        |            continue
        |        union_m.update(ms)
        |    for b in list(held_mouse - union_m):
        |        sync_mouse(b, False)
        |    for b in list(union_m - held_mouse):
        |        sync_mouse(b, True)
        |
        |def release_all_mouse():
        |    slot_mouse.clear()
        |    for b in list(held_mouse):
        |        sync_mouse(b, False)
        |
        |def release_all_keys():
        |    slot_keys.clear()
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
        |def build_player_keys(slot, mask, lx, ly, lt, rt, genre, solo_dual_bind):
        |    out = set()
        |    def add(cond, name):
        |        if cond: out.add(name)
        |    if genre == "FIGHT":
        |        up = ly < -7500 or (mask & (1<<11)) != 0
        |        down = ly > 7500 or (mask & (1<<12)) != 0
        |        left = lx < -7500 or (mask & (1<<13)) != 0
        |        right = lx > 7500 or (mask & (1<<14)) != 0
        |        if slot == 2:
        |            add(up, "UP"); add(down, "DOWN"); add(left, "LEFT"); add(right, "RIGHT")
        |            add((mask & (1<<0)) != 0, "ENTER")
        |            add((mask & (1<<1)) != 0, "RSHIFT")
        |            add((mask & (1<<2)) != 0, "RCTRL")
        |            add((mask & (1<<3)) != 0, "M")
        |            add(rt > 35, "SLASH")
        |        elif slot == 3:
        |            add(up, "Q"); add(down, "E"); add(left, "R"); add(right, "F")
        |            add((mask & (1<<0)) != 0, "Z"); add((mask & (1<<1)) != 0, "X")
        |        elif slot == 4:
        |            add(up, "G"); add(down, "C"); add(left, "Z"); add(right, "X")
        |        else:
        |            add(up, "W"); add(down, "S"); add(left, "A"); add(right, "D")
        |            if solo_dual_bind:
        |                add(up, "UP"); add(down, "DOWN"); add(left, "LEFT"); add(right, "RIGHT")
        |            add((mask & (1<<2)) != 0, "J")
        |            add((mask & (1<<3)) != 0, "K")
        |            add((mask & (1<<5)) != 0, "L")
        |            add((mask & (1<<0)) != 0, "U")
        |            add((mask & (1<<1)) != 0, "I")
        |            add((mask & (1<<4)) != 0, "O")
        |            add(rt > 35, "SPACE")
        |            add(lt > 35, "LSHIFT")
        |            add((mask & (1<<6)) != 0, "TAB")
        |            add((mask & (1<<8)) != 0, "ESC")
        |        return out
        |
        |    gas = rt > 30 or ly < -7500 or (mask & (1<<11)) != 0
        |    brake = lt > 30 or ly > 7500 or (mask & (1<<12)) != 0
        |    steer_l = lx < -6500 or (mask & (1<<13)) != 0
        |    steer_r = lx > 6500 or (mask & (1<<14)) != 0
        |    if slot == 2:
        |        add(gas, "UP"); add(brake, "DOWN"); add(steer_l, "LEFT"); add(steer_r, "RIGHT")
        |        add((mask & (1<<0)) != 0, "ENTER")
        |        add((mask & (1<<1)) != 0, "RSHIFT")
        |        add((mask & (1<<2)) != 0, "RCTRL")
        |        add((mask & (1<<3)) != 0, "M")
        |        add((mask & (1<<5)) != 0, "SLASH")
        |    elif slot == 3:
        |        add(gas, "I"); add(brake, "K"); add(steer_l, "J"); add(steer_r, "L")
        |        add((mask & (1<<0)) != 0, "Z"); add((mask & (1<<1)) != 0, "X")
        |    elif slot == 4:
        |        add(gas, "U"); add(brake, "O"); add(steer_l, "C"); add(steer_r, "Q")
        |    else:
        |        add(gas, "W"); add(brake, "S"); add(steer_l, "A"); add(steer_r, "D")
        |        if solo_dual_bind:
        |            add(gas, "UP"); add(brake, "DOWN"); add(steer_l, "LEFT"); add(steer_r, "RIGHT")
        |        add((mask & (1<<0)) != 0, "SPACE")
        |        add((mask & (1<<1)) != 0, "R" if genre == "RACE" else "F")
        |        add((mask & (1<<2)) != 0, "E" if genre == "RACE" else "G")
        |        add((mask & (1<<3)) != 0, "LSHIFT" if genre == "RACE" else "E")
        |        add((mask & (1<<4)) != 0, "Q")
        |        add((mask & (1<<5)) != 0, "C" if genre == "RACE" else "LSHIFT")
        |        add((mask & (1<<6)) != 0, "TAB")
        |        add((mask & (1<<8)) != 0, "ESC")
        |    return out
        |
        |active_genre = "WEB"
        |
        |while True:
        |    data, addr = sock.recvfrom(1024)
        |    now = time.monotonic()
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
        |    requested_slot = max(1, min(4, flags_slot & 0x0F))
        |    slot = resolve_player_slot(addr[0], requested_slot, now)
        |    split_mode = (flags_slot & 0x10) != 0
        |    mouse_mode = (flags_slot & 0x20) != 0
        |    keymap_mode = (flags_slot & 0x40) != 0
        |    mask, lx, ly, rx, ry, lt, rt = struct.unpack("<HhhhhBB", data[4:16])
        |    multi_player = len(slot_last_seen) >= 2
        |    solo_dual_bind = (not split_mode) and (not multi_player) and slot == 1
        |
        |    if split_mode:
        |        apply_slot_mouse(slot, set(), now)
        |        desired = build_player_keys(slot, mask, lx, ly, lt, rt, active_genre, solo_dual_bind=False)
        |        apply_slot_keys(slot, desired, now)
        |        continue
        |
        |    if keymap_mode or mouse_mode:
        |        if mouse_mode:
        |            send_mouse_move(int(rx / 1800), int(ry / 1800))
        |            m_set = set()
        |            if rt > 40: m_set.add(1)
        |            if lt > 40: m_set.add(2)
        |            apply_slot_mouse(slot, m_set, now)
        |        else:
        |            apply_slot_mouse(slot, set(), now)
        |
        |        if keymap_mode:
        |            if mouse_mode:
        |                desired = build_player_keys(slot, mask, lx, ly, lt, rt, "FPS", solo_dual_bind=False)
        |                apply_slot_keys(slot, desired, now)
        |            elif active_genre == "FIGHT":
        |                desired = build_player_keys(slot, mask, lx, ly, lt, rt, "FIGHT", solo_dual_bind=solo_dual_bind)
        |                apply_slot_keys(slot, desired, now)
        |            else:
        |                desired = build_player_keys(slot, mask, lx, ly, lt, rt, active_genre, solo_dual_bind=solo_dual_bind)
        |                apply_slot_keys(slot, desired, now)
        |        continue
        |
        |    apply_slot_mouse(slot, set(), now)
        |    pad = get_pad(slot)
        |    if pad is not None:
        |        if slot in slot_keys:
        |            apply_slot_keys(slot, set(), now)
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
        |        # Fallback keyboard mode if vgamepad not installed (auto-splits P1 WASD + P2 Arrows)
        |        gas = rt > 35 or ly < -8500 or (mask & (1<<11)) != 0
        |        brake = lt > 35 or ly > 8500 or (mask & (1<<12)) != 0
        |        steer_l = lx < -7500 or (mask & (1<<13)) != 0
        |        steer_r = lx > 7500 or (mask & (1<<14)) != 0
        |        if solo_dual_bind:
        |            sync_key("W", gas); sync_key("UP", gas)
        |            sync_key("S", brake); sync_key("DOWN", brake)
        |            sync_key("A", steer_l); sync_key("LEFT", steer_l)
        |            sync_key("D", steer_r); sync_key("RIGHT", steer_r)
        |            sync_key("SPACE", (mask & (1<<0)) != 0)
        |            sync_key("R", (mask & (1<<1)) != 0)
        |            sync_key("E", (mask & (1<<2)) != 0)
        |            sync_key("LSHIFT", (mask & (1<<3)) != 0)
        |            slot_keys[1] = {k for k in ("W", "S", "A", "D", "SPACE", "R", "E", "LSHIFT") if k in held_keys}
        |            slot_last_seen[1] = now
        |        else:
        |            desired = build_player_keys(slot, mask, lx, ly, lt, rt, active_genre, solo_dual_bind=False)
        |            apply_slot_keys(slot, desired, now)
        |""".trimMargin()
}
