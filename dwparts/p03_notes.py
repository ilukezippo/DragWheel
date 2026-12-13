"""DragWheel: Sticky notes: a note on the desktop that saves itself (a .txt file you can open anywhere)

Run by dragwheel.pyw in its own namespace (see dwparts/__init__.py).
"""
# ruff: noqa: F821, F405, F403
from __future__ import annotations

NOTE_EXTS = {"txt", "text", "md", "log"}           # floated, these open as an editable sticky note
NOTE_COLORS = [                                    # name, paper, top bar, text
    ("Yellow", "#fff4b0", "#fce77d", "#26231a"),
    ("Green", "#d4f2c9", "#b6e5a7", "#1b2618"),
    ("Pink", "#ffd6e4", "#fdbbd0", "#2a1a20"),
    ("Blue", "#d3e8ff", "#b5d6fb", "#18202b"),
    ("Purple", "#e7dbff", "#d3c0fb", "#211a2c"),
    ("Charcoal", "#34353a", "#2a2b2f", "#eceef1"),
]


def default_notes_base() -> Path:
    from PySide6.QtCore import QStandardPaths
    return Path(QStandardPaths.writableLocation(QStandardPaths.DocumentsLocation) or Path.home())


def notes_folder() -> Path:
    """Where new sticky notes are kept: Documents › DragWheel Notes, or a DragWheel Notes folder in a cloud
    (OneDrive, Google Drive…) chosen from a note's ⋯ menu, so they follow you to your other PCs."""
    base = settings().value("notes_base", "") or ""
    return Path(base) / "DragWheel Notes" if base else default_notes_base() / "DragWheel Notes"


def _note_states() -> list:
    try:
        v = json.loads(settings().value("sticky_notes", "[]") or "[]")
        return v if isinstance(v, list) else []
    except (TypeError, ValueError):
        return []


# ---------------------------------------------------------------- lists in a note (the same rules as on Android)
# Lines can be a checklist (☐ / ☑), choices (○ / ◉), bullets (•) or numbered (1. 2. 3.). They're plain characters
# at the start of the line, so the .txt reads fine anywhere. Enter continues the list like in Word, Enter on an
# empty item ends it, and clicking a ☐ ticks it.
NOTE_BOX, NOTE_BOXED, NOTE_RADIO, NOTE_RADIOED, NOTE_BULLET = "☐ ", "☑ ", "○ ", "◉ ", "• "


def note_prefix(line: str):
    import re
    for p in (NOTE_BOX, NOTE_BOXED, NOTE_RADIO, NOTE_RADIOED, NOTE_BULLET):
        if line.startswith(p):
            return p
    m = re.match(r"(\d{1,3})\. ", line)
    return m.group(0) if m else None


def note_kind(prefix):
    if prefix is None:
        return None
    return {NOTE_BOX: "check", NOTE_BOXED: "check", NOTE_RADIO: "radio", NOTE_RADIOED: "radio",
            NOTE_BULLET: "bullet"}.get(prefix, "number")


def _ls(t: str, i: int) -> int:
    i = max(0, min(i, len(t)))
    while i > 0 and t[i - 1] != "\n":
        i -= 1
    return i


def _le(t: str, i: int) -> int:
    i = max(0, min(i, len(t)))
    while i < len(t) and t[i] != "\n":
        i += 1
    return i


def _line(t: str, start: int) -> str:
    return t[start:_le(t, start)]


def _fresh(kind: str, n: int) -> str:
    return {"check": NOTE_BOX, "radio": NOTE_RADIO, "bullet": NOTE_BULLET}.get(kind, f"{n}. ")


def note_renumber(doc):
    """Numbered lines that follow each other count 1, 2, 3… again."""
    import re
    t = doc.text()
    s, n, fixes = 0, 0, []
    while True:
        m = re.match(r"(\d{1,3})\. ", _line(t, s))
        if m:
            n += 1
            if m.group(1) != str(n):
                fixes.append((s, len(m.group(0)), f"{n}. "))
        else:
            n = 0
        e = _le(t, s)
        if e >= len(t):
            break
        s = e + 1
    for st, ln, new in reversed(fixes):
        doc.replace(st, st + ln, new)


def note_toggle_list(doc, a: int, b: int, kind: str):
    """The list buttons: the selected lines become (or stop being) a checklist / choices / bullets / numbered."""
    import re
    t = doc.text()
    starts = [_ls(t, a)]
    while True:
        e = _le(t, starts[-1])
        if e >= max(a, b) or e >= len(t):
            break
        starts.append(e + 1)
    every = all(note_kind(note_prefix(_line(t, s))) == kind for s in starts)
    n = 0
    if starts[0] > 0:
        m = re.match(r"(\d{1,3})\. ", _line(t, _ls(t, starts[0] - 1)))
        n = int(m.group(1)) if m else 0
    plan = []
    for s in starts:
        old = note_prefix(_line(t, s))
        n += 1
        plan.append((s, len(old or ""), "" if every else _fresh(kind, n)))
    for s, ln, new in reversed(plan):
        doc.replace(s, s + ln, new)
    note_renumber(doc)


def note_new_line(doc, at: int) -> int:
    """Enter was pressed (a new line starts at [at]): the next ☐ / • / 2. comes by itself; Enter on an empty item
    ends the list. Returns where the cursor goes."""
    import re
    t = doc.text()
    if at <= 0 or at > len(t) or t[at - 1] != "\n":
        return at
    ps = _ls(t, at - 1)
    prev = _line(t, ps)
    p = note_prefix(prev)
    if p is None:
        return at
    if prev in (p, p.rstrip()):                       # an empty item: the list ends here
        doc.replace(ps, at, "")
        note_renumber(doc)
        return ps
    k = note_kind(p)
    nxt = _fresh(k, int(re.match(r"(\d{1,3})", prev).group(1)) + 1 if k == "number" else 0)
    doc.replace(at, at, nxt)
    if k == "number":
        note_renumber(doc)
    return at + len(nxt)


def note_tap(doc, offset: int) -> bool:
    """A click at [offset]: on a ☐ it ticks, on a ○ it picks that choice (and un-picks the ones next to it)."""
    t = doc.text()
    s = _ls(t, offset)
    if offset - s > 1:
        return False
    p = note_prefix(_line(t, s))
    if p in (NOTE_BOX, NOTE_BOXED):
        doc.replace(s, s + 1, (NOTE_BOXED if p == NOTE_BOX else NOTE_BOX)[0])
        return True
    if p in (NOTE_RADIO, NOTE_RADIOED):
        top = s
        while top > 0 and note_kind(note_prefix(_line(t, _ls(t, top - 1)))) == "radio":
            top = _ls(t, top - 1)
        i = top
        while True:
            pp = note_prefix(_line(t, i))
            if note_kind(pp) != "radio":
                break
            want = NOTE_RADIOED if i == s else NOTE_RADIO
            if pp != want:
                doc.replace(i, i + 1, want[0])
                t = doc.text()
            e = _le(t, i)
            if e >= len(t):
                break
            i = e + 1
        return True
    return False


class _QtNoteDoc:
    """note_* functions edit a QTextEdit through this (keeping the bold, sizes… around what they change)."""

    def __init__(self, edit):
        self.edit = edit

    def text(self):
        return self.edit.toPlainText()

    def replace(self, a, b, s):
        from PySide6.QtGui import QTextCursor
        c = QTextCursor(self.edit.document())
        c.setPosition(a)
        c.setPosition(b, QTextCursor.KeepAnchor)
        c.insertText(s)


def _note_formats() -> dict:
    try:
        v = json.loads(settings().value("note_formats", "{}") or "{}")
        return v if isinstance(v, dict) else {}
    except (TypeError, ValueError):
        return {}


class StickyNote(QWidget):
    """A sticky note on the desktop. It's a plain text file (new notes go in Documents › DragWheel Notes; a .txt you
    float is edited in place) and saves itself as you type. Drag it by the top, resize from the corner; ⋯ has the
    colours, Keep on top, text size and Delete. Open notes come back when DragWheel starts."""
    closed = Signal(object)
    changed = Signal()            # moved, resized, recoloured: the app saves where the notes are
    SHADOW = 10

    def __init__(self, path, state=None):
        from PySide6.QtWidgets import QSizeGrip, QTextEdit, QToolButton
        st = state or {}
        self.on_top = bool(st.get("on_top", False))
        super().__init__(None, Qt.FramelessWindowHint | Qt.Tool | (Qt.WindowStaysOnTopHint if self.on_top else Qt.Widget))
        self.setAttribute(Qt.WA_TranslucentBackground)
        self.setAttribute(Qt.WA_DeleteOnClose)
        self.path = Path(path)
        self.mine = self.path.parent == notes_folder()        # a note we made (not a .txt you floated)
        self.color = st.get("color") if st.get("color") in [c[0] for c in NOTE_COLORS] \
            else settings().value("note_color", "Yellow")
        self.font_pt = float(st.get("font") or 11.5)
        self.direction = 0                                 # 0 each line by its first letter, 1 right to left, 2 left to right
        self._enc, self._bom, self._nl, self._saved = "utf-8", False, "\r\n", ""
        self._drag = None
        self.setWindowTitle(self.path.stem)
        self.setWindowIcon(app_icon())
        outer = QVBoxLayout(self)
        m = self.SHADOW
        outer.setContentsMargins(m, m - 2, m, m + 2)
        outer.setSpacing(0)

        self.head = QWidget()
        self.head.setFixedHeight(32)
        self.head.setCursor(Qt.SizeAllCursor)
        hl = QHBoxLayout(self.head)
        hl.setContentsMargins(8, 2, 6, 0)
        hl.setSpacing(2)

        def tb(text, tip, fn):
            b = QToolButton()
            b.setText(text)
            b.setToolTip(tip)
            b.setCursor(Qt.PointingHandCursor)
            b.setFixedSize(26, 26)
            b.clicked.connect(fn)
            return b
        self.new_b = tb("+", tr("New sticky note"), lambda: self.app_new())
        self.title = QLabel("" if self.mine else self.path.name)
        self.title.setStyleSheet("background:transparent;font:600 8.5pt 'Segoe UI'")
        self.menu_b = tb("⋯", tr("Menu"), self._menu)
        self.close_b = tb("✕", tr("Close note"), self.close_by_user)
        hl.addWidget(self.new_b)
        hl.addWidget(self.title, 1)
        hl.addWidget(self.menu_b)
        hl.addWidget(self.close_b)
        outer.addWidget(self.head)

        self.edit = QTextEdit()
        self.edit.setAcceptRichText(False)
        self.edit.setFrameShape(QFrame.NoFrame)
        self.edit.setPlaceholderText(tr("Write a note…"))
        self.edit.setVerticalScrollBarPolicy(Qt.ScrollBarAsNeeded)
        outer.addWidget(self.edit, 1)
        foot = QHBoxLayout()
        foot.setContentsMargins(6, 0, 2, 2)
        foot.setSpacing(0)
        # the format bar: like Word — bold, italic, underline, strikethrough, size, lists and direction
        self.fmt_b = {}

        def fb(key, text, tip, fn, font=""):
            b = QToolButton()
            b.setText(text)
            b.setToolTip(tip)
            b.setCursor(Qt.PointingHandCursor)
            b.setFixedSize(23, 23)
            b.setFocusPolicy(Qt.NoFocus)                  # the text keeps the cursor and the selection
            b.setProperty("fmtfont", font)
            b.clicked.connect(fn)
            self.fmt_b[key] = b
            foot.addWidget(b)
            return b

        def gap():
            g = QWidget()
            g.setFixedWidth(5)
            foot.addWidget(g)
        fb("b", "B", tr("Bold") + " (Ctrl+B)", lambda: self._style("b"), "800")
        fb("i", "I", tr("Italic") + " (Ctrl+I)", lambda: self._style("i"), "italic 600")
        fb("u", "U", tr("Underline") + " (Ctrl+U)", lambda: self._style("u"), "underline 600")
        fb("s", "S", tr("Strikethrough"), lambda: self._style("s"), "strike 600")
        fb("big", "A+", tr("Bigger text") + " (Ctrl+])", lambda: self._size(True), "600")
        fb("small", "A−", tr("Smaller text") + " (Ctrl+[)", lambda: self._size(False), "600")
        gap()
        fb("check", "☑", tr("Checklist"), lambda: self._list("check"))
        fb("radio", "◉", tr("Choices"), lambda: self._list("radio"))
        fb("bullet", "•", tr("Bullets") + " (Ctrl+Shift+L)", lambda: self._list("bullet"), "900")
        fb("number", "1.", tr("Numbering"), lambda: self._list("number"), "600")
        gap()
        fb("rtl", "", tr("Right to left"), lambda: self._set_dir(1))
        fb("ltr", "", tr("Left to right"), lambda: self._set_dir(2))
        for k in ("b", "i", "u", "s", "rtl", "ltr"):
            self.fmt_b[k].setCheckable(True)
        foot.addStretch(1)
        self.grip = QSizeGrip(self)
        foot.addWidget(self.grip, 0, Qt.AlignRight | Qt.AlignBottom)
        outer.addLayout(foot)
        self.edit.installEventFilter(self)
        self.edit.viewport().installEventFilter(self)
        self.edit.cursorPositionChanged.connect(self._show_state)
        self.edit.selectionChanged.connect(self._show_state)

        self._read()
        self._apply_style()
        self._save_timer = QTimer(self, singleShot=True, interval=500, timeout=self._write)
        self.edit.document().contentsChanged.connect(lambda: self._save_timer.start())   # text, bold, sizes…
        from PySide6.QtCore import QFileSystemWatcher
        self._watch = QFileSystemWatcher([str(self.path)], self)
        self._watch.fileChanged.connect(self._outside_change)
        self.resize(int(st.get("w") or 300), int(st.get("h") or 300))
        if "x" in st and "y" in st and QGuiApplication.screenAt(QPoint(int(st["x"]) + 30, int(st["y"]) + 30)):
            self.move(int(st["x"]), int(st["y"]))
        else:
            self.move(QCursor.pos() - QPoint(150, 20))
        self.app_new = lambda: None              # the app sets this: a new note next to this one

    def _read(self):
        try:
            data = self.path.read_bytes()
        except OSError:
            data = b""
        self._bom = data.startswith(b"\xef\xbb\xbf")
        self._nl = "\r\n" if b"\r\n" in data or not data else "\n"
        import locale
        for enc in ("utf-8-sig", locale.getpreferredencoding(False) or "cp1252", "latin-1"):
            try:
                text = data.decode(enc)
                self._enc = "utf-8" if enc == "utf-8-sig" else enc
                break
            except UnicodeDecodeError:
                continue
        text = text.replace("\r\n", "\n")
        self._saved = text
        self.edit.blockSignals(True)
        self.edit.document().blockSignals(True)
        self.edit.setPlainText(text)
        f = _note_formats().get(self._fmt_key(), {})
        self.direction = int(f.get("dir", 0) or 0)
        if f.get("h") == self._hash(text):              # the formatting fits the text (not changed elsewhere)
            self._put_spans(f.get("spans") or [])
        self._apply_dir()
        self.edit.document().blockSignals(False)
        self.edit.blockSignals(False)
        self._saved_fmt = self._fmt_now()

    # ---- formatting: kept beside the text (the .txt stays plain), by the note's name
    def _fmt_key(self):
        return ("mine:" + self.path.name) if self.mine else os.path.normcase(str(self.path))

    @staticmethod
    def _hash(text):
        import hashlib
        return hashlib.sha1(text.encode("utf-8", "replace")).hexdigest()[:16]

    def _spans(self):
        """[start, end, "b" | "i" | "u" | "s" | "z", size] for the styled parts (the same as on Android)."""
        from PySide6.QtGui import QFont
        out = []
        doc = self.edit.document()
        blk = doc.begin()
        while blk.isValid():
            it = blk.begin()
            while not it.atEnd():
                fr = it.fragment()
                if fr.isValid():
                    cf, a = fr.charFormat(), fr.position()
                    b = a + fr.length()
                    marks = []
                    if cf.fontWeight() >= QFont.DemiBold:
                        marks.append(("b", None))
                    if cf.fontItalic():
                        marks.append(("i", None))
                    if cf.fontUnderline():
                        marks.append(("u", None))
                    if cf.fontStrikeOut():
                        marks.append(("s", None))
                    pt = cf.fontPointSize()
                    if pt > 0 and abs(pt / self.font_pt - 1) > 0.02:
                        marks.append(("z", round(pt / self.font_pt, 2)))
                    for k, v in marks:
                        same = [r for r in out if r[2] == k and r[1] == a and (k != "z" or r[3] == v)]
                        if same:
                            same[0][1] = b                     # it carries on from the part before
                        else:
                            out.append([a, b, k] + ([v] if k == "z" else []))
                it += 1
            blk = blk.next()
        return out

    def _put_spans(self, spans):
        from PySide6.QtGui import QFont, QTextCharFormat, QTextCursor
        n = len(self.edit.toPlainText())
        for r in spans:
            try:
                a, b, k = int(r[0]), int(r[1]), r[2]
            except (TypeError, ValueError, IndexError):
                continue
            a, b = max(0, min(a, n)), max(0, min(b, n))
            if b <= a:
                continue
            f = QTextCharFormat()
            if k == "b":
                f.setFontWeight(QFont.Bold)
            elif k == "i":
                f.setFontItalic(True)
            elif k == "u":
                f.setFontUnderline(True)
            elif k == "s":
                f.setFontStrikeOut(True)
            elif k == "z" and len(r) > 3:
                f.setFontPointSize(max(5.0, self.font_pt * float(r[3])))
            else:
                continue
            c = QTextCursor(self.edit.document())
            c.setPosition(a)
            c.setPosition(b, QTextCursor.KeepAnchor)
            c.mergeCharFormat(f)

    def _fmt_now(self):
        return {"h": self._hash(self.edit.toPlainText()), "spans": self._spans(), "dir": self.direction}

    def _save_fmt(self):
        now = self._fmt_now()
        if now == getattr(self, "_saved_fmt", None):
            return
        all_ = _note_formats()
        if now["spans"] or now["dir"]:
            all_[self._fmt_key()] = now
        else:
            all_.pop(self._fmt_key(), None)
        settings().setValue("note_formats", json.dumps(all_, ensure_ascii=False))
        self._saved_fmt = now

    def _write(self):
        text = self.edit.toPlainText()
        self._save_fmt()
        if text == self._saved:
            return
        try:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            data = text.replace("\n", self._nl).encode(self._enc, errors="replace")
            if self._bom:
                data = b"\xef\xbb\xbf" + data
            self._watch.removePath(str(self.path))       # our own save isn't a change from outside
            self.path.write_bytes(data)
            self._saved = text
            self._watch.addPath(str(self.path))
            self.title.setToolTip("")
        except OSError as e:
            winsys.log(f"sticky note: {e}")
            self.title.setText(tr("Couldn't save"))
            self.title.setToolTip(str(e))

    def _outside_change(self, _p):
        """Changed in another app: show the new text (if nothing was typed here since the last save)."""
        if self.edit.toPlainText() == self._saved and self.path.exists():
            cur = self.edit.textCursor().position()
            self._read()
            c = self.edit.textCursor()
            c.setPosition(min(cur, len(self.edit.toPlainText())))
            self.edit.setTextCursor(c)
        if self.path.exists() and str(self.path) not in self._watch.files():
            self._watch.addPath(str(self.path))           # editors that save by replacing the file

    def _colors(self):
        return next(c for c in NOTE_COLORS if c[0] == self.color)

    @staticmethod
    def _dir_icon(rtl, ink):
        """Lines lined up on one side, with an arrow: the direction buttons."""
        from PySide6.QtGui import QIcon
        pm = QPixmap(36, 36)
        pm.fill(Qt.transparent)
        p = QPainter(pm)
        p.setRenderHint(QPainter.Antialiasing)
        p.setPen(QPen(QColor(ink), 3, Qt.SolidLine, Qt.RoundCap))
        for y, w in ((8, 22), (16, 15), (24, 22)):
            x = 32 - w if rtl else 4
            p.drawLine(x, y, x + w, y)
        y = 31
        p.drawLine(6, y, 30, y)
        tip = 6 if rtl else 30
        d = 5 if rtl else -5
        p.drawLine(tip, y, tip + d, y - 4)
        p.drawLine(tip, y, tip + d, y + 4)
        p.end()
        return QIcon(pm)

    def _apply_style(self):
        _n, paper, head, ink = self._colors()
        self.fmt_b["rtl"].setIcon(self._dir_icon(True, ink))
        self.fmt_b["ltr"].setIcon(self._dir_icon(False, ink))
        self.head.setStyleSheet(f"background:transparent;color:{ink}")
        self.title.setStyleSheet(f"background:transparent;color:{ink};font:600 8.5pt 'Segoe UI'")
        btn = (f"QToolButton{{background:transparent;color:{ink};border:none;border-radius:6px;"
               f"font:700 12pt 'Segoe UI'}}QToolButton:hover{{background:rgba(0,0,0,0.10)}}")
        for b in (self.new_b, self.menu_b, self.close_b):
            b.setStyleSheet(btn)
        for b in self.fmt_b.values():
            extra = {"800": "font-weight:800", "italic 600": "font-style:italic;font-weight:600",
                     "underline 600": "text-decoration:underline;font-weight:600",
                     "strike 600": "text-decoration:line-through;font-weight:600", "600": "font-weight:600",
                     "900": "font-weight:900"}.get(b.property("fmtfont") or "", "")
            b.setStyleSheet(f"QToolButton{{background:transparent;color:{ink};border:none;border-radius:5px;"
                            f"font-family:'Segoe UI';font-size:10pt;{extra}}}"
                            "QToolButton:hover{background:rgba(0,0,0,0.10)}"
                            "QToolButton:checked{background:rgba(0,0,0,0.20)}")
        self.edit.setStyleSheet(
            f"QTextEdit{{background:transparent;color:{ink};border:none;selection-background-color:rgba(0,0,0,0.18);"
            f"padding:6px 10px 6px 12px;font:{self.font_pt}pt 'Segoe UI'}}"
            "QScrollBar:vertical{background:transparent;width:8px}"
            "QScrollBar::handle:vertical{background:rgba(0,0,0,0.18);border-radius:4px;min-height:24px}"
            "QScrollBar::add-line,QScrollBar::sub-line{height:0}")
        self.update()

    def paintEvent(self, e):
        p = QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        _n, paper, head, _ink = self._colors()
        m = self.SHADOW
        r = QRectF(self.rect()).adjusted(m, m - 2, -m, -m + 2)
        for i in range(m, 0, -2):                       # a soft shadow
            p.setPen(Qt.NoPen)
            p.setBrush(QColor(0, 0, 0, int(26 * (1 - i / m)) + 3))
            p.drawRoundedRect(r.adjusted(-i / 2, -i / 2 + 2, i / 2, i / 2 + 2), 12 + i / 2, 12 + i / 2)
        p.setBrush(QColor(paper))
        p.drawRoundedRect(r, 12, 12)
        top = QPainterPath()
        top.addRoundedRect(QRectF(r.x(), r.y(), r.width(), 44), 12, 12)
        clip = QPainterPath()
        clip.addRect(QRectF(r.x(), r.y(), r.width(), 32))
        p.fillPath(top.intersected(clip), QColor(head))

    # ---- moving by the top bar
    def mousePressEvent(self, e):
        if e.button() == Qt.LeftButton and e.position().y() < self.SHADOW + 32:
            self._drag = e.globalPosition().toPoint() - self.pos()

    def mouseMoveEvent(self, e):
        if self._drag is not None:
            self.move(e.globalPosition().toPoint() - self._drag)

    def mouseReleaseEvent(self, e):
        if self._drag is not None:
            self._drag = None
            self.changed.emit()

    def resizeEvent(self, e):
        super().resizeEvent(e)
        self.changed.emit()

    # ---- ⋯ menu
    def _menu(self):
        menu = QMenu(self)
        from PySide6.QtGui import QIcon as _I
        for name, paper, head, _ink in NOTE_COLORS:
            pm = QPixmap(28, 28)
            pm.fill(Qt.transparent)
            pp = QPainter(pm)
            pp.setRenderHint(QPainter.Antialiasing)
            pp.setPen(QPen(QColor(head), 3))
            pp.setBrush(QColor(paper))
            pp.drawEllipse(QRectF(3, 3, 22, 22))
            pp.end()
            a = menu.addAction(_I(pm), tr(name), lambda n=name: self._set_color(n))
            a.setCheckable(True)
            a.setChecked(name == self.color)
        menu.addSeparator()
        a = menu.addAction(tr("Keep on top"), self._toggle_top)
        a.setCheckable(True)
        a.setChecked(self.on_top)
        menu.addAction(tr("Bigger text"), lambda: self._font(1.5))
        menu.addAction(tr("Smaller text"), lambda: self._font(-1.5))
        menu.addSeparator()
        if _APP is not None:
            km = menu.addMenu(tr("Keep notes in"))
            cur = os.path.normcase(str(notes_folder().parent))
            places = [(tr("This PC (Documents)"), default_notes_base())] + [(name, Path(folder))
                                                                         for name, folder in cloud_folders()]
            for label, base in places:
                a = km.addAction(label, lambda b=base: _APP.move_notes(b))
                a.setCheckable(True)
                a.setChecked(os.path.normcase(str(base)) == cur)
            km.addSeparator()
            km.addAction(tr("Choose a folder…"), self._choose_notes_folder)
            km.setToolTipsVisible(True)
            menu.addAction(tr("Show all notes"), _APP.open_all_notes)
        menu.addAction(tr("Show in Explorer"), lambda: (self._write(), winsys.reveal(str(self.path))))
        if self.mine:
            menu.addAction(tr("Delete note"), self._delete)
        menu.exec(self.menu_b.mapToGlobal(QPoint(0, self.menu_b.height())))

    def _choose_notes_folder(self):
        from PySide6.QtWidgets import QFileDialog
        d = QFileDialog.getExistingDirectory(self, tr("Keep notes in"), str(notes_folder().parent))
        if d and _APP is not None:
            _APP.move_notes(Path(d))

    def relocate(self, new_path):
        """The notes folder moved (Keep notes in…): carry on with the same note in its new place."""
        self._watch.removePath(str(self.path))
        old_key = self._fmt_key()
        self.path = Path(new_path)
        self.mine = self.path.parent == notes_folder()
        if self._fmt_key() != old_key:
            all_ = _note_formats()
            if old_key in all_:
                all_[self._fmt_key()] = all_.pop(old_key)
                settings().setValue("note_formats", json.dumps(all_, ensure_ascii=False))
        if self.path.exists():
            self._watch.addPath(str(self.path))

    def _set_color(self, name):
        self.color = name
        settings().setValue("note_color", name)          # the next new note gets it too
        self._apply_style()
        self.changed.emit()

    def _toggle_top(self):
        self.on_top = not self.on_top
        self.setWindowFlag(Qt.WindowStaysOnTopHint, self.on_top)
        self.show()
        self.changed.emit()

    def _font(self, d):
        spans = self._spans()
        self.font_pt = max(8.0, min(28.0, self.font_pt + d))
        self._apply_style()
        self._put_spans([r for r in spans if r[2] == "z"])     # bigger parts stay bigger than the rest
        self.changed.emit()

    # ---- the format bar
    def _has(self, k):
        """Whether the selection (or what you type next) is bold / italic / underlined / struck through."""
        from PySide6.QtGui import QFont, QTextCursor
        c = self.edit.textCursor()

        def on(cf):
            return {"b": cf.fontWeight() >= QFont.DemiBold, "i": cf.fontItalic(), "u": cf.fontUnderline(),
                    "s": cf.fontStrikeOut()}[k]
        if not c.hasSelection():
            return on(self.edit.currentCharFormat())
        a, b = c.selectionStart(), c.selectionEnd()
        t = QTextCursor(self.edit.document())
        for pos in range(a + 1, b + 1):
            t.setPosition(pos)
            if not on(t.charFormat()):
                return False
        return True

    def _style(self, k):
        from PySide6.QtGui import QFont, QTextCharFormat
        want = not self._has(k)
        f = QTextCharFormat()
        if k == "b":
            f.setFontWeight(QFont.Bold if want else QFont.Normal)
        elif k == "i":
            f.setFontItalic(want)
        elif k == "u":
            f.setFontUnderline(want)
        else:
            f.setFontStrikeOut(want)
        self.edit.mergeCurrentCharFormat(f)              # the selection, or what you type next
        self._show_state()

    def _size(self, bigger):
        from PySide6.QtGui import QTextCharFormat
        cur = self.edit.currentCharFormat().fontPointSize() or self.font_pt
        steps = [0.75, 0.85, 1.0, 1.25, 1.5, 1.8, 2.2]
        r = cur / self.font_pt
        i = next((n for n, v in enumerate(steps) if v >= r - 0.01), len(steps) - 1)
        i = max(0, min(len(steps) - 1, i + (1 if bigger else -1)))
        f = QTextCharFormat()
        f.setFontPointSize(self.font_pt * steps[i])
        self.edit.mergeCurrentCharFormat(f)

    def _list(self, kind):
        c = self.edit.textCursor()
        c.beginEditBlock()                                 # one Ctrl+Z undoes it
        note_toggle_list(_QtNoteDoc(self.edit), c.selectionStart(), c.selectionEnd(), kind)
        c.endEditBlock()

    def _set_dir(self, d):
        self.direction = 0 if self.direction == d else d     # pressed again: back to automatic
        self._apply_dir()
        self._show_state()
        self._save_timer.start()

    def _apply_dir(self):
        from PySide6.QtGui import QTextBlockFormat, QTextCursor
        doc = self.edit.document()
        d = {1: Qt.RightToLeft, 2: Qt.LeftToRight}.get(self.direction, Qt.LayoutDirectionAuto)
        opt = doc.defaultTextOption()
        opt.setTextDirection(d)
        doc.setDefaultTextOption(opt)
        c = QTextCursor(doc)
        c.select(QTextCursor.Document)
        bf = QTextBlockFormat()
        bf.setLayoutDirection(d)
        c.mergeBlockFormat(bf)

    def _show_state(self):
        for k in ("b", "i", "u", "s"):
            self.fmt_b[k].setChecked(self._has(k))
        self.fmt_b["rtl"].setChecked(self.direction == 1)
        self.fmt_b["ltr"].setChecked(self.direction == 2)

    def eventFilter(self, obj, e):
        from PySide6.QtCore import QEvent as _E
        if obj is self.edit and e.type() == _E.KeyPress:
            ctrl = bool(e.modifiers() & Qt.ControlModifier)
            k = e.key()
            if ctrl and k in (Qt.Key_B, Qt.Key_I, Qt.Key_U):
                self._style({Qt.Key_B: "b", Qt.Key_I: "i", Qt.Key_U: "u"}[k])
                return True
            if ctrl and k in (Qt.Key_BracketRight, Qt.Key_BracketLeft):
                self._size(k == Qt.Key_BracketRight)
                return True
            if ctrl and e.modifiers() & Qt.ShiftModifier and k == Qt.Key_L:
                self._list("bullet")
                return True
            if k in (Qt.Key_Return, Qt.Key_Enter) and not (e.modifiers() & ~Qt.KeypadModifier):
                c = self.edit.textCursor()
                c.beginEditBlock()
                c.insertText("\n")
                at = note_new_line(_QtNoteDoc(self.edit), c.position())
                c.endEditBlock()
                c = self.edit.textCursor()
                c.setPosition(at)
                self.edit.setTextCursor(c)
                return True
        if obj is self.edit.viewport():
            if e.type() == _E.MouseButtonPress and e.button() == Qt.LeftButton:
                self._press_at = e.position().toPoint()
            elif e.type() == _E.MouseButtonRelease and e.button() == Qt.LeftButton:
                p = e.position().toPoint()
                if getattr(self, "_press_at", None) is not None and (p - self._press_at).manhattanLength() < 4:
                    c = self.edit.cursorForPosition(p)
                    blk = c.block()
                    # only a click on the ☐ / ○ itself (its first two characters), not anywhere on the line
                    if c.position() - blk.position() <= 1 and note_prefix(blk.text()) in \
                            (NOTE_BOX, NOTE_BOXED, NOTE_RADIO, NOTE_RADIOED):
                        cc = self.edit.textCursor()
                        cc.beginEditBlock()
                        note_tap(_QtNoteDoc(self.edit), blk.position())
                        cc.endEditBlock()
                self._press_at = None
        return super().eventFilter(obj, e)

    def _delete(self):
        if self.edit.toPlainText().strip():
            box = QMessageBox(self)
            box.setWindowTitle(APP)
            box.setStyleSheet(i18n.css(DIALOG_CSS))
            box.setText(tr("Delete this note?"))
            box.setInformativeText(tr("It goes to the Recycle Bin."))
            yes = box.addButton(tr("Delete note"), QMessageBox.DestructiveRole)
            box.addButton(QMessageBox.Cancel).setText(tr("Cancel"))
            box.exec()
            if box.clickedButton() is not yes:
                return
        self._save_timer.stop()
        self._watch.removePath(str(self.path))
        try:
            if self.path.exists():
                winsys.recycle(str(self.path))
        except OSError as e:
            winsys.log(f"sticky note delete: {e}")
        all_ = _note_formats()
        if all_.pop(self._fmt_key(), None) is not None:
            settings().setValue("note_formats", json.dumps(all_, ensure_ascii=False))
        self._deleted = True
        self.close_by_user()

    def close_by_user(self):
        """✕, Ctrl+W or Delete: this note no longer comes back. Any other close (Windows restarting or shutting
        down, DragWheel quitting) keeps it, so it opens again next time."""
        self.by_user = True
        self.close()

    def state(self):
        return {"path": str(self.path), "x": self.x(), "y": self.y(), "w": self.width(), "h": self.height(),
                "color": self.color, "on_top": self.on_top, "font": self.font_pt}

    def keyPressEvent(self, e):
        if e.modifiers() & Qt.ControlModifier and e.key() == Qt.Key_N:
            self.app_new()
            return
        if e.modifiers() & Qt.ControlModifier and e.key() == Qt.Key_W:
            self.close_by_user()
            return
        super().keyPressEvent(e)

    def closeEvent(self, e):
        if not getattr(self, "_deleted", False):
            self._write()
            if getattr(self, "by_user", False) and self.mine and not self.edit.toPlainText().strip():
                try:                                        # an empty note you closed isn't kept
                    self.path.unlink(missing_ok=True)
                except OSError:
                    pass
        self.closed.emit(self)
        super().closeEvent(e)
