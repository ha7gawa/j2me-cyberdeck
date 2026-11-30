#!/usr/bin/env python3
"""
Безопасная диагностика Nokia 3109c по USB (только чтение!):
1. USB-модем (AT-команды: AT+CGMM, AT+CGMR, AT+CBC — точный % заряда и статус ЗУ,
   AT+CSQ — сигнал GSM в dBm, AT+COPS? — оператор).
2. Nokia USB Phonet ({4f919102-...}):
   - 0x1B: версия прошивки, ревизия железа (HW)
   - 0x19: внутренние часы телефона с точностью до секунды
   - 0x17: блок питания EM (статус ЗУ, деления 4/4, сырые телеметрические поля 0x17/0x18)
   - 0x0A: уровень сигнала GSM (проценты и dBm)

Запуск:
  python -I tools/nokia_diag.py            разовый снимок
  python -I tools/nokia_diag.py --watch 10 мониторинг каждые 10 с
"""
import ctypes
import ctypes.wintypes as wt
import re
import struct
import subprocess
import sys
import time
import winreg

k32 = ctypes.WinDLL('kernel32', use_last_error=True)
k32.CreateFileW.restype = wt.HANDLE
k32.CreateFileW.argtypes = [wt.LPCWSTR, wt.DWORD, wt.DWORD, ctypes.c_void_p,
                            wt.DWORD, wt.DWORD, wt.HANDLE]
k32.CreateEventW.restype = wt.HANDLE
k32.CreateEventW.argtypes = [ctypes.c_void_p, wt.BOOL, wt.BOOL, wt.LPCWSTR]
k32.ReadFile.argtypes = [wt.HANDLE, ctypes.c_void_p, wt.DWORD, ctypes.c_void_p, ctypes.c_void_p]
k32.WriteFile.argtypes = [wt.HANDLE, ctypes.c_void_p, wt.DWORD, ctypes.c_void_p, ctypes.c_void_p]
k32.GetOverlappedResult.argtypes = [wt.HANDLE, ctypes.c_void_p, ctypes.POINTER(wt.DWORD), wt.BOOL]
k32.WaitForSingleObject.argtypes = [wt.HANDLE, wt.DWORD]
k32.CancelIo.argtypes = [wt.HANDLE]
k32.CloseHandle.argtypes = [wt.HANDLE]

PHONET_CLASS = '{4f919102-4adf-11d5-882d-00b0d02fe381}'
INVALID = wt.HANDLE(-1).value


class OVERLAPPED(ctypes.Structure):
    _fields_ = [('Internal', ctypes.c_void_p), ('InternalHigh', ctypes.c_void_p),
                ('Offset', wt.DWORD), ('OffsetHigh', wt.DWORD), ('hEvent', wt.HANDLE)]


def find_phonet():
    key = winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE,
                         r'SYSTEM\CurrentControlSet\Control\DeviceClasses\\' + PHONET_CLASS)
    res = []
    i = 0
    while True:
        try:
            sub = winreg.EnumKey(key, i)
            i += 1
        except OSError:
            break
        if 'pid_0064' in sub.lower():
            res.append('\\\\?\\' + sub[4:])
    return res


def io_op(h, fn, buf, timeout_ms=1200):
    ev = k32.CreateEventW(None, True, False, None)
    ov = OVERLAPPED(hEvent=ev)
    n = wt.DWORD(0)
    ok = fn(h, buf, len(buf), ctypes.byref(n), ctypes.byref(ov))
    if not ok:
        err = ctypes.get_last_error()
        if err != 997:
            k32.CloseHandle(ev)
            raise OSError(f'WinError {err}')
        if k32.WaitForSingleObject(ev, timeout_ms) != 0:
            k32.CancelIo(h)
            k32.CloseHandle(ev)
            return b''
        k32.GetOverlappedResult(h, ctypes.byref(ov), ctypes.byref(n), False)
    k32.CloseHandle(ev)
    return buf.raw[:n.value]


def send_phonet(h, res_id, payload, dst=0x00, src=0x10):
    frame = bytes([0x1B, dst, src, res_id]) + struct.pack('>H', len(payload)) + payload
    wbuf = ctypes.create_string_buffer(frame, len(frame))
    io_op(h, k32.WriteFile, wbuf, 1200)
    for _ in range(4):
        rbuf = ctypes.create_string_buffer(2048)
        r = io_op(h, k32.ReadFile, rbuf, 600)
        if not r:
            break
        if len(r) >= 6 and r[3] == res_id:
            return r
    return b''


def read_phonet_info():
    out = {}
    paths = find_phonet()
    if not paths:
        return out
    h = k32.CreateFileW(paths[0], 0xC0000000, 0, None, 3, 0x40000000, None)
    if h == INVALID:
        return out
    try:
        # 1) Версия прошивки и ревизия железа (0x1B)
        r = send_phonet(h, 0x1B, bytes([0x00, 0x01, 0x00, 0x07, 0x01, 0x00]))
        if len(r) > 16:
            txt = ''.join(chr(b) if 32 <= b < 127 or b == 10 else ' ' for b in r[16:])
            out['fw'] = ' | '.join(s.strip() for s in txt.splitlines() if s.strip())
        r = send_phonet(h, 0x1B, bytes([0x00, 0x01, 0x00, 0x07, 0x02, 0x00]))
        if len(r) > 16:
            out['hw'] = r[16:].split(b'\x00', 1)[0].decode('ascii', 'ignore').strip()

        # 2) Часы телефона (0x19)
        r = send_phonet(h, 0x19, bytes([0x00, 0x01, 0x00, 0x0A, 0x00, 0x00]))
        if len(r) >= 23:
            yr = struct.unpack('>H', r[16:18])[0]
            mo, dy, hh, mm, ss = r[18], r[19], r[20], r[21], r[22]
            out['clock'] = f'{yr:04d}-{mo:02d}-{dy:02d} {hh:02d}:{mm:02d}:{ss:02d}'

        # 3) Батарея и питание EM (0x17 0x0A)
        r = send_phonet(h, 0x17, bytes([0x00, 0x01, 0x00, 0x0A, 0x01, 0x00]))
        if len(r) >= 16:
            out['em_charger'] = r[14]
        r = send_phonet(h, 0x17, bytes([0x00, 0x01, 0x00, 0x0A, 0x02, 0x00]))
        if len(r) >= 16:
            out['bars'] = f'{r[14]}/{r[15]}'
        r = send_phonet(h, 0x17, bytes([0x00, 0x01, 0x00, 0x0A, 0x04, 0x00]))
        if len(r) >= 16:
            out['em_sb17'] = struct.unpack('>H', r[14:16])[0]
        r = send_phonet(h, 0x17, bytes([0x00, 0x01, 0x00, 0x0A, 0x08, 0x00]))
        if len(r) >= 16:
            out['em_sb18'] = struct.unpack('>H', r[14:16])[0]

        # 4) Сигнал GSM (0x0A)
        r = send_phonet(h, 0x0A, bytes([0x00, 0x01, 0x00, 0x0B, 0x00, 0x02, 0x00, 0x00, 0x00]))
        if len(r) >= 16:
            out['sig_pct'] = r[14]
            out['sig_dbm'] = -r[15]
    finally:
        k32.CloseHandle(h)
    return out


def read_at_info():
    ps = r"""
$m = Get-WmiObject Win32_POTSModem | Where-Object { $_.Name -match 'Nokia' } | Select-Object -First 1
if (-not $m) { exit 1 }
$sp = New-Object System.IO.Ports.SerialPort $m.AttachedTo, 115200, 'None', 8, 'One'
$sp.ReadTimeout = 800; $sp.WriteTimeout = 800; $sp.DtrEnable = $true; $sp.RtsEnable = $true
$sp.Open()
Write-Output ("PORT=" + $m.AttachedTo)
foreach ($c in @('AT+CGMM','AT+CBC','AT+CSQ','AT+COPS?')) {
  $sp.DiscardInBuffer(); $sp.Write("$c`r"); Start-Sleep -Milliseconds 220
  $r = ($sp.ReadExisting() -replace "`r|`n",' ')
  Write-Output ("$c=" + $r)
}
$sp.Close()
"""
    res = subprocess.run(['powershell', '-NoProfile', '-Command', ps],
                         capture_output=True, text=True, timeout=10)
    out = {}
    if res.returncode != 0:
        return out
    for ln in res.stdout.splitlines():
        if ln.startswith('PORT='):
            out['port'] = ln.split('=', 1)[1].strip()
        elif ln.startswith('AT+CGMM='):
            m = re.search(r'Nokia\s+[\w-]+', ln)
            if m:
                out['model'] = m.group(0)
        elif ln.startswith('AT+CBC='):
            m = re.search(r'\+CBC:\s*(\d+),(\d+)', ln)
            if m:
                out['cbc_state'] = int(m.group(1))
                out['cbc_pct'] = int(m.group(2))
        elif ln.startswith('AT+CSQ='):
            m = re.search(r'\+CSQ:\s*(\d+),(\d+)', ln)
            if m:
                rssi = int(m.group(1))
                out['csq_rssi'] = rssi
                out['csq_dbm'] = (-113 + 2 * rssi) if rssi <= 31 else None
        elif ln.startswith('AT+COPS?='):
            m = re.search(r'\+COPS:\s*\d+,\d+,"([^"]+)"', ln)
            if m:
                out['oper'] = m.group(1)
    return out


def print_snapshot():
    at = read_at_info()
    ph = read_phonet_info()
    if not at and not ph:
        print('Nokia 3109c не обнаружена по USB.')
        return False
    st_map = {0: 'от батареи', 1: 'подключено ЗУ / зарядка', 2: 'нет батареи'}
    print('=== Диагностика Nokia 3109c (USB AT + Phonet) ===')
    if 'model' in at:
        print(f"Модель:    {at['model']} ({at.get('port', '?')})")
    if 'fw' in ph:
        print(f"Прошивка:  {ph['fw']}")
    if 'hw' in ph:
        print(f"Железо HW: {ph['hw']}")
    if 'clock' in ph:
        print(f"Часы:      {ph['clock']}")
    if 'cbc_pct' in at:
        st = st_map.get(at['cbc_state'], str(at['cbc_state']))
        bars = ph.get('bars', '?')
        print(f"Батарея:   {at['cbc_pct']}% ({st}), шкала {bars}")
    if 'em_sb17' in ph or 'em_sb18' in ph:
        bt = {1: 'Li-Ion', 2: 'NiMH', 3: 'Li-Pol'}.get(ph.get('em_charger'), str(ph.get('em_charger')))
        print(f"EM-данные: тип АКБ={bt} | sb0x17={ph.get('em_sb17')} | sb0x18={ph.get('em_sb18')}")
    if 'csq_dbm' in at:
        dbm = f"{at['csq_dbm']} dBm" if at['csq_dbm'] is not None else 'нет'
        ph_sig = f" (Phonet: {ph.get('sig_pct')}% / {ph.get('sig_dbm')} dBm)" if 'sig_pct' in ph else ''
        op = f", сеть {at['oper']}" if 'oper' in at else ''
        print(f"Сигнал:    {dbm} (CSQ {at['csq_rssi']}/31){ph_sig}{op}")
    return True


def main():
    if len(sys.argv) >= 2 and sys.argv[1] == '--watch':
        sec = int(sys.argv[2]) if len(sys.argv) >= 3 else 10
        print(f'Мониторинг каждые {sec} с (Ctrl+C для выхода)...')
        while True:
            at = read_at_info()
            ph = read_phonet_info()
            ts = time.strftime('%H:%M:%S')
            print(f"[{ts}] bat={at.get('cbc_pct')}% (st={at.get('cbc_state')}, bars={ph.get('bars')}) "
                  f"sb17={ph.get('em_sb17')} sb18={ph.get('em_sb18')} sig={at.get('csq_dbm')}dBm")
            time.sleep(sec)
    else:
        print_snapshot()


if __name__ == '__main__':
    main()
