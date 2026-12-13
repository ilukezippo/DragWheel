def test_note_saves_and_reloads(dw, qapp, tmp_path, monkeypatch):
    monkeypatch.setitem(dw, "notes_folder", lambda: tmp_path)
    p = tmp_path / "n.txt"
    p.write_bytes(b"")
    note = dw["StickyNote"](str(p), {"x": 10, "y": 10, "w": 200, "h": 180, "color": "Blue"})
    note.edit.setPlainText("hello\nworld")
    note._write()
    assert p.read_bytes() == b"hello\r\nworld"
    st = note.state()
    assert st["color"] == "Blue" and st["path"] == str(p)
    p.write_bytes(b"changed")
    note._outside_change(str(p))
    assert note.edit.toPlainText() == "changed"
    note.close_by_user()
    qapp.processEvents()


def test_note_keeps_encoding(dw, qapp, tmp_path):
    p = tmp_path / "bom.txt"
    p.write_bytes(b"\xef\xbb\xbfcaf\xc3\xa9\n")
    note = dw["StickyNote"](str(p), {})
    assert note.edit.toPlainText() == "café\n"
    note.edit.setPlainText("café!\n")
    note._write()
    assert p.read_bytes() == b"\xef\xbb\xbfcaf\xc3\xa9!\n"
    note.close()


class _Doc:
    def __init__(self, t):
        self.t = t

    def text(self):
        return self.t

    def replace(self, a, b, s):
        self.t = self.t[:a] + s + self.t[b:]


def test_note_lists(dw):
    d = _Doc("Milk\nBread")
    dw["note_toggle_list"](d, 0, len(d.t), "check")
    assert d.t == "☐ Milk\n☐ Bread"
    dw["note_toggle_list"](d, 0, len(d.t), "check")
    assert d.t == "Milk\nBread"
    dw["note_toggle_list"](d, 0, len(d.t), "number")
    assert d.t == "1. Milk\n2. Bread"
    dw["note_toggle_list"](d, 0, 3, "bullet")
    assert d.t == "• Milk\n1. Bread"


def test_note_enter_and_tap(dw):
    d = _Doc("1. one\n")
    at = dw["note_new_line"](d, len(d.t))
    assert d.t == "1. one\n2. " and at == len(d.t)
    d.t += "\n"
    at = dw["note_new_line"](d, len(d.t))            # Enter on the empty "2. " ends the list
    assert d.t == "1. one\n" and at == len(d.t)
    d = _Doc("1. a\n\n2. b")
    dw["note_new_line"](d, 5)
    assert d.t == "1. a\n2. \n3. b"
    d = _Doc("☐ a\n○ x\n○ y")
    assert dw["note_tap"](d, 0) and d.t == "☑ a\n○ x\n○ y"
    assert dw["note_tap"](d, d.t.index("○ y")) and d.t == "☑ a\n○ x\n◉ y"
    assert dw["note_tap"](d, d.t.index("○ x")) and d.t == "☑ a\n◉ x\n○ y"
    assert not dw["note_tap"](d, 2)


def test_note_formatting_saved(dw, qapp, tmp_path, monkeypatch):
    from PySide6.QtGui import QTextCursor
    monkeypatch.setitem(dw, "notes_folder", lambda: tmp_path)
    dw["settings"]().remove("note_formats")
    p = tmp_path / "f.txt"
    p.write_bytes(b"")
    note = dw["StickyNote"](str(p), {})
    note.edit.setPlainText("hello world")
    c = note.edit.textCursor()
    c.setPosition(0)
    c.setPosition(5, QTextCursor.KeepAnchor)
    note.edit.setTextCursor(c)
    note._style("b")
    assert note._has("b")
    note._size(True)
    note._set_dir(1)
    note._write()
    assert p.read_bytes() == b"hello world"                    # the file stays plain text
    spans = note._spans()
    assert [0, 5, "b"] in spans and [0, 5, "z", 1.25] in spans
    note.close()
    again = dw["StickyNote"](str(p), {})
    assert again._spans() == spans and again.direction == 1
    c = again.edit.textCursor()
    c.setPosition(7)
    again.edit.setTextCursor(c)
    assert not again._has("b")
    # Enter in a checklist adds the next box; a click-free tick through note_tap keeps the bold
    again.edit.setPlainText("")
    again._list("check")
    assert again.edit.toPlainText() == "☐ "
    again.close()
    p.write_bytes(b"changed elsewhere")                         # edited in Notepad: the old bold no longer fits
    third = dw["StickyNote"](str(p), {})
    assert third._spans() == [] and third.direction == 1
    third.close()
