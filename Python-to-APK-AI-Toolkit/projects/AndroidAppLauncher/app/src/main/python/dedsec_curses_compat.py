"""Restricted text-console adapter for Smart Notes' original curses UI.
No shell or filesystem access; the Android host owns input and rendering.
"""
from collections import deque
import dedsec_script_console as console

A_REVERSE = 1
A_BOLD = 2
A_DIM=4
A_UNDERLINE=8
COLOR_GREEN,COLOR_YELLOW,COLOR_BLUE,COLOR_MAGENTA=2,3,4,5
class error(Exception):pass
def use_default_colors():pass
def set_escdelay(ms):pass
KEY_ENTER=10
COLOR_BLACK,COLOR_CYAN,COLOR_RED,COLOR_WHITE=0,6,1,7
def color_pair(n): return 0
def start_color(): pass
def init_pair(*args): pass
def endwin(): pass
KEY_UP, KEY_DOWN, KEY_LEFT, KEY_RIGHT, KEY_BACKSPACE, KEY_DC = range(0x110000, 0x110006)
_COMMANDS = {'/up': KEY_UP, '/down': KEY_DOWN, '/left': KEY_LEFT,
             '/right': KEY_RIGHT, '/backspace': KEY_BACKSPACE, '/delete': KEY_DC,
             '/enter': 10, '/esc': 27, '/save': 24, '/cancel': 3}
_screen = None

class Screen:
    def __init__(self):
        game=getattr(console._bridge,"isTimedGame",lambda:False)()
        self.rows, self.cols = (36,60) if game else (25,56)
        self.game=game
        self.delay=-1
        self.keys = deque()
        self.attr = 0
        self.erase()

    def _resize(self):
        # Host fixtures and older adapters may not expose geometry.
        try:
            rows = max(12, min(120, int(console._bridge.terminalRows())))
            cols = max(20, min(200, int(console._bridge.terminalColumns())))
        except (AttributeError, TypeError, ValueError):
            return
        if (rows, cols) == (self.rows, self.cols):
            return
        old = getattr(self, 'grid', [])
        self.rows, self.cols = rows, cols
        self.grid = [[' '] * cols for _ in range(rows)]
        for y, row in enumerate(old[:rows]):
            self.grid[y][:min(cols,len(row))] = row[:cols]

    def getmaxyx(self):
        self._resize()
        return self.rows, self.cols
    def keypad(self, enabled): pass
    def nodelay(self, enabled): self.delay=0 if enabled else -1
    def timeout(self, value): self.delay=value
    def leaveok(self,enabled):pass
    def noutrefresh(self):pass
    def addnstr(self,y,x,text,n,attr=0):self.addstr(y,x,str(text)[:n],attr)
    def addch(self,y,x,ch,attr=0):self.addstr(y,x,chr(ch) if isinstance(ch,int) else ch,attr)
    def move(self, y, x): pass
    def attron(self, attr): self.attr |= attr
    def attroff(self, attr): self.attr &= ~attr

    def erase(self):
        self._resize()
        self.grid = [[' '] * self.cols for _ in range(self.rows)]
        self.attr = 0

    clear = erase

    def addstr(self, y, x, text, attr=0):
        if not 0 <= y < self.rows: return
        text = str(text)
        if (attr | self.attr) & A_REVERSE and text.strip():
            text = '>' + text.strip() + '<'
        for i, char in enumerate(text):
            if 0 <= x+i < self.cols:
                self.grid[y][x+i] = char

    def refresh(self):
        if console._bridge.isCancelled(): raise KeyboardInterrupt()
        if self.keys: return
        lines = [''.join(row).rstrip() for row in self.grid]
        frame = '\n'.join(lines).strip('\n')
        if self.game:
            console._bridge.renderFrame("\n".join(lines))
            return
        console._bridge.clearOutput()
        console._bridge.write(frame + '\n\n'
            '/up /down /left /right /enter /esc\n'
            '/save /cancel /backspace /delete\n')

    def getch(self):
        if console._bridge.isCancelled(): raise KeyboardInterrupt()
        while not self.keys:
            value = console.read(timeout=max(.001,self.delay/1000) if self.delay>=0 else 0)
            if value is None:
                if self.delay>=0:return -1
                raise KeyboardInterrupt()
            if value=="/backspace" and self.game:self.keys.append(127)
            elif value in _COMMANDS: self.keys.append(_COMMANDS[value])
            elif not value: self.keys.append(10)
            else:
                if value.startswith('//'): value = value[1:]
                self.keys.extend(ord(c) for c in value)
        return self.keys.popleft()

def initscr():
    global _screen
    if _screen is None: _screen = Screen()
    return _screen

def noecho(): pass
def cbreak(): pass
def curs_set(value): pass

def doupdate():
    if _screen is not None:_screen.refresh()

def wrapper(fn):
    global _screen
    _screen = Screen()
    try: return fn(_screen)
    finally: _screen = None
