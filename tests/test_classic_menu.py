import sys
import types

import winsys


class FakeReg(types.ModuleType):
    """Enough of winreg for the classic-menu switch: keys are paths, values a dict."""
    HKEY_CURRENT_USER = "HKCU"
    REG_SZ = 1
    KEY_ALL_ACCESS = 0xF003F

    def __init__(self):
        super().__init__("winreg")
        self.keys = {}

    class _K:
        def __init__(self, reg, path):
            self.reg, self.path = reg, path

        def __enter__(self):
            return self

        def __exit__(self, *a):
            return False

    def OpenKey(self, root, path, *_):
        if path.lower() not in self.keys:
            raise OSError(path)
        return self._K(self, path.lower())

    def CreateKey(self, root, path):
        parts = path.lower().split("\\")
        for i in range(1, len(parts) + 1):
            self.keys.setdefault("\\".join(parts[:i]), {})
        return self._K(self, path.lower())

    def SetValueEx(self, k, name, _r, _t, value):
        self.keys[k.path][name] = value

    def EnumKey(self, k, i):
        kids = sorted(p[len(k.path) + 1:] for p in self.keys if p.startswith(k.path + "\\") and
                      "\\" not in p[len(k.path) + 1:])
        if i >= len(kids):
            raise OSError
        return kids[i]

    def DeleteKey(self, root, path):
        path = path.lower()
        if any(p.startswith(path + "\\") for p in self.keys):
            raise OSError("has subkeys")
        self.keys.pop(path, None)


def test_classic_menu_on_off(monkeypatch):
    reg = FakeReg()
    monkeypatch.setitem(sys.modules, "winreg", reg)
    monkeypatch.setattr(winsys, "IS_WIN", True)
    monkeypatch.setattr(winsys, "log", lambda *_: None)
    assert not winsys.classic_menu_enabled() and winsys.classic_menu_needs(True) and not winsys.classic_menu_needs(False)
    winsys.set_classic_menu(True)
    for clsid in winsys._CLASSIC_MENU_CLSIDS:
        assert reg.keys[rf"software\classes\clsid\{clsid}\inprocserver32".lower()] == {"": ""}
    assert winsys.classic_menu_enabled() and not winsys.classic_menu_needs(True)
    winsys.set_classic_menu(False)
    assert not any("clsid\\{" in p for p in reg.keys) and not winsys.classic_menu_needs(False)
    # 1.2.3's switch only made the first key: shown off, and turning off still cleans it up
    reg.CreateKey("HKCU", rf"Software\Classes\CLSID\{winsys._CLASSIC_MENU_CLSIDS[0]}\InprocServer32")
    assert not winsys.classic_menu_enabled() and winsys.classic_menu_needs(False) and winsys.classic_menu_needs(True)
