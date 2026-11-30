"""Минимальный клиент OBEX FTP для Nokia через USB-интерфейсы драйвера
Nokia Connectivity Cable Driver (интерфейсы IF_OBX, класс {4f919100-...}).

Каждая команда: одна операция, ожидание ответа с таймаутом, без зависаний.

  python -I obexftp.py probe                  найти интерфейс с OBEX FTP
  python -I obexftp.py ls   [папка/папка]     список папки (только чтение)
  python -I obexftp.py get  папка файл локальный_файл
  python -I obexftp.py put  папка локальный_файл
"""
import ctypes
import ctypes.wintypes as wt
import os
import struct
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
k32.ResetEvent.argtypes = [wt.HANDLE]

INVALID = wt.HANDLE(-1).value
GENERIC_RW = 0x80000000 | 0x40000000
OPEN_EXISTING = 3
FILE_FLAG_OVERLAPPED = 0x40000000
ERROR_IO_PENDING = 997
WAIT_OBJECT_0 = 0

OBEX_CLASS = '{4f919100-4adf-11d5-882d-00b0d02fe381}'
FTP_UUID = bytes.fromhex('F9EC7BC4953C11D2984E525400DC9E09')

OK, CONTINUE = 0xA0, 0x90
NAMES = {0xA0: 'OK', 0x90: 'Continue', 0xC0: 'Bad Request', 0xC1: 'Unauthorized',
         0xC3: 'Forbidden', 0xC4: 'Not Found', 0xC5: 'Method Not Allowed',
         0xCC: 'Precondition Failed', 0xCD: 'Request Entity Too Large',
         0xD0: 'Internal Server Error', 0xD3: 'Service Unavailable'}


class OVERLAPPED(ctypes.Structure):
    _fields_ = [('Internal', ctypes.c_void_p), ('InternalHigh', ctypes.c_void_p),
                ('Offset', wt.DWORD), ('OffsetHigh', wt.DWORD), ('hEvent', wt.HANDLE)]


def obex_paths():
    """Пути интерфейсов OBEX телефона из реестра."""
    res = []
    key = winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE,
                         r'SYSTEM\CurrentControlSet\Control\DeviceClasses' + '\\' + OBEX_CLASS)
    i = 0
    while True:
        try:
            name = winreg.EnumKey(key, i)
        except OSError:
            break
        i += 1
        if 'VID_0421' in name.upper():
            res.append('\\\\?\\' + name[4:])
    return sorted(res)


class Dev:
    def __init__(self, path):
        self.h = k32.CreateFileW(path, GENERIC_RW, 0, None, OPEN_EXISTING,
                                 FILE_FLAG_OVERLAPPED, None)
        if self.h == INVALID:
            raise OSError(ctypes.get_last_error(), 'CreateFile ' + path)
        self.ev = k32.CreateEventW(None, True, False, None)

    def close(self):
        k32.CloseHandle(self.ev)
        k32.CloseHandle(self.h)

    def _io(self, fn, buf, n, timeout):
        ov = OVERLAPPED()
        ov.hEvent = self.ev
        k32.ResetEvent(self.ev)
        got = wt.DWORD(0)
        if not fn(self.h, buf, n, None, ctypes.byref(ov)):
            err = ctypes.get_last_error()
            if err != ERROR_IO_PENDING:
                raise OSError(err, 'I/O failed')
            if k32.WaitForSingleObject(self.ev, int(timeout * 1000)) != WAIT_OBJECT_0:
                k32.CancelIo(self.h)
                k32.GetOverlappedResult(self.h, ctypes.byref(ov), ctypes.byref(got), True)
                raise TimeoutError('phone did not answer in %.0f s' % timeout)
        if not k32.GetOverlappedResult(self.h, ctypes.byref(ov), ctypes.byref(got), True):
            raise OSError(ctypes.get_last_error(), 'GetOverlappedResult')
        return got.value

    def write(self, data, timeout=8):
        buf = ctypes.create_string_buffer(data, len(data))
        n = self._io(k32.WriteFile, buf, len(data), timeout)
        if n != len(data):
            raise OSError(0, 'short write %d/%d' % (n, len(data)))

    def read_packet(self, timeout=8):
        buf = ctypes.create_string_buffer(65536)
        data = b''
        deadline = time.time() + timeout
        while True:
            left = deadline - time.time()
            if left <= 0:
                raise TimeoutError('incomplete answer: %r' % data[:16])
            n = self._io(k32.ReadFile, buf, 65536, left)
            data += buf.raw[:n]
            if len(data) >= 3:
                need = struct.unpack('>H', data[1:3])[0]
                if len(data) >= need:
                    return data[:need]


# ---------------- OBEX пакеты

def h_unicode(hi, s):
    b = (s + '\0').encode('utf-16-be') if s is not None else b''
    return bytes([hi]) + struct.pack('>H', 3 + len(b)) + b


def h_bytes(hi, b):
    return bytes([hi]) + struct.pack('>H', 3 + len(b)) + b


def h_u32(hi, v):
    return bytes([hi]) + struct.pack('>I', v)


def parse_headers(b):
    out = []
    i = 0
    while i < len(b):
        hi = b[i]
        kind = hi >> 6
        if kind in (0, 1):
            ln = struct.unpack('>H', b[i + 1:i + 3])[0]
            out.append((hi, b[i + 3:i + ln]))
            i += ln
        elif kind == 2:
            out.append((hi, b[i + 1:i + 2]))
            i += 2
        else:
            out.append((hi, b[i + 1:i + 5]))
            i += 5
    return out


class Obex:
    def __init__(self, dev):
        self.d = dev
        self.cid = None
        self.maxlen = 255

    def req(self, opcode, body=b'', timeout=8):
        pkt = bytes([opcode]) + struct.pack('>H', 3 + len(body)) + body
        self.d.write(pkt, timeout)
        return self.d.read_packet(timeout)

    def cid_h(self):
        return h_u32(0xCB, self.cid) if self.cid is not None else b''

    def connect(self, target=FTP_UUID):
        body = bytes([0x10, 0x00]) + struct.pack('>H', 0x2000)
        if target:
            body += h_bytes(0x46, target)
        r = self.req(0x80, body)
        code = r[0]
        if code == OK:
            # На карту памяти Nokia 3109c принимает только пакеты до 512 байт
            self.maxlen = min(int(os.environ.get('OBEX_MAX', '512')),
                              struct.unpack('>H', r[5:7])[0])
            for hi, v in parse_headers(r[7:]):
                if hi == 0xCB:
                    self.cid = struct.unpack('>I', v)[0]
        return code, r

    def disconnect(self):
        try:
            return self.req(0x81, self.cid_h())[0]
        except Exception:
            return None

    def setpath(self, name=None, up=False, create=False):
        flags = (1 if up else 0) | (0 if create else 2)
        body = bytes([flags, 0]) + self.cid_h()
        if not up:
            body += h_unicode(0x01, name or '')
        return self.req(0x85, body)[0]

    def get(self, name=None, mime=None, timeout=20):
        hdr = self.cid_h()
        if name is not None:
            hdr += h_unicode(0x01, name)
        if mime:
            hdr += h_bytes(0x42, mime.encode() + b'\0')
        data = b''
        r = self.req(0x83, hdr, timeout)
        while True:
            for hi, v in parse_headers(r[3:]):
                if hi in (0x48, 0x49):
                    data += v
            if r[0] == CONTINUE:
                r = self.req(0x83, self.cid_h(), timeout)
                continue
            return r[0], data

    def put(self, name, data, timeout=20, pause=0.05, mime=None):
        first = self.cid_h() + h_unicode(0x01, name)
        if mime:
            first += h_bytes(0x42, mime.encode() + b'\0')
        if os.environ.get('OBEX_NO_LENGTH') != '1':
            first += h_u32(0xC3, len(data))
        room = self.maxlen - 3 - 3 - 16
        off = 0
        hdr = first
        self.packets = 0
        while True:
            chunk = data[off:off + room - len(hdr)]
            off += len(chunk)
            last = off >= len(data)
            body = hdr + h_bytes(0x49 if last else 0x48, chunk)
            r = self.req(0x82 if last else 0x02, body, timeout)
            self.packets += 1
            self.last_answer = r
            if last:
                return r[0]
            if r[0] != CONTINUE:
                return r[0]
            hdr = b''  # Connection ID только в первом пакете операции
            time.sleep(pause)


def name(code):
    return '0x%02X %s' % (code, NAMES.get(code, ''))


def open_ftp():
    errors = []
    for p in obex_paths():
        try:
            d = Dev(p)
        except OSError as e:
            errors.append('%s: %s' % (p[-50:], e))
            continue
        o = Obex(d)
        try:
            code, r = o.connect()
            if code == OK and o.cid is not None:
                return o, p
            errors.append('%s: connect %s' % (p[-50:], name(code)))
        except Exception as e:
            errors.append('%s: %s' % (p[-50:], e))
        d.close()
    raise SystemExit('OBEX FTP not found:\n  ' + '\n  '.join(errors))


def cd(o, folder):
    for part in [x for x in folder.replace('\\', '/').split('/') if x]:
        c = o.setpath(part)
        if c != OK:
            raise SystemExit('cd %s: %s' % (part, name(c)))


def main():
    cmd = sys.argv[1]
    if cmd == 'paths':
        for p in obex_paths():
            print(p)
        return
    if cmd == 'push':
        # Object Push: соединение без цели FTP, файл попадает во входящие
        # как принятое сообщение. Аргументы: файл тип-MIME
        data = open(sys.argv[2], 'rb').read()
        fname = sys.argv[2].replace('\\', '/').split('/')[-1]
        for p in obex_paths():
            try:
                d = Dev(p)
            except OSError as e:
                print('open', p[-50:], e)
                continue
            o = Obex(d)
            try:
                code, r = o.connect(target=None)
                print('push connect on', p[-60:], ':', name(code), 'max packet', o.maxlen)
                if code == OK:
                    c = o.put(fname, data, mime=sys.argv[3])
                    print('push:', name(c), fname, len(data), 'bytes, type', sys.argv[3])
                    o.disconnect()
                    d.close()
                    return
            except Exception as e:
                print('push error', e)
            d.close()
        raise SystemExit('push failed')
    o, p = open_ftp()
    print('OBEX FTP on', p[-60:], 'cid', o.cid, 'max packet', o.maxlen)
    try:
        if cmd == 'probe':
            pass
        elif cmd == 'ls':
            cd(o, sys.argv[2] if len(sys.argv) > 2 else '')
            code, data = o.get(mime='x-obex/folder-listing')
            print('listing:', name(code))
            print(data.decode('utf-8', 'replace'))
        elif cmd == 'get':
            cd(o, sys.argv[2])
            code, data = o.get(sys.argv[3])
            print('get:', name(code), len(data), 'bytes')
            if code == OK:
                open(sys.argv[4], 'wb').write(data)
        elif cmd == 'put':
            cd(o, sys.argv[2])
            data = open(sys.argv[3], 'rb').read()
            fname = sys.argv[3].replace('\\', '/').split('/')[-1]
            t0 = time.time()
            code = o.put(fname, data)
            dt = time.time() - t0
            print('put:', name(code), fname, len(data), 'bytes, %.1f s, %.1f KB/s'
                  % (dt, len(data) / 1024 / max(dt, 0.001)),
                  '| packets sent:', o.packets, '| last answer:', o.last_answer.hex())
        elif cmd == 'verify':
            cd(o, sys.argv[2])
            local = open(sys.argv[3], 'rb').read()
            fname = sys.argv[3].replace('\\', '/').split('/')[-1]
            code, data = o.get(fname)
            same = code == OK and data == local
            print('verify:', name(code), fname, len(data), 'bytes on phone,',
                  'IDENTICAL' if same else 'DIFFERENT')
            if not same:
                sys.exit(2)
        elif cmd == 'rm':
            cd(o, sys.argv[2])
            # Удаление в OBEX: PUT с именем и без тела
            r = o.req(0x82, o.cid_h() + h_unicode(0x01, sys.argv[3]))
            print('rm', sys.argv[3], ':', name(r[0]))
        elif cmd == 'mkdir':
            parent, new = sys.argv[2], sys.argv[3]
            cd(o, parent)
            c = o.setpath(new, create=True)
            print('mkdir', new, ':', name(c))
    finally:
        o.disconnect()
        o.d.close()


if __name__ == '__main__':
    main()
