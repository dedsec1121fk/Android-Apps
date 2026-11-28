"""Restricted text-console adapter for Smart Notes' original curses UI.
No shell or filesystem access; the Android host owns input and rendering.
"""
from collections import deque
import dedsec_script_console as console

A_REVERSE = 1
A_BOLD = 2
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
        self.rows, self.cols = 25, 56
        self.keys = deque()
        self.attr = 0
        self.erase()

    def getmaxyx(self): return self.rows, self.cols
    def keypad(self, enabled): pass
    def nodelay(self, enabled): pass
    def timeout(self, value): pass
    def move(self, y, x): pass
    def attron(self, attr): self.attr |= attr
    def attroff(self, attr): self.attr &= ~attr

    def erase(self):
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
        console._bridge.clearOutput()
        console._bridge.write(frame + '\n\n'
            '/up /down /left /right /enter /esc\n'
            '/save /cancel /backspace /delete\n')

    def getch(self):
        if console._bridge.isCancelled(): raise KeyboardInterrupt()
        while not self.keys:
            value = console.read()
            if value is None: raise KeyboardInterrupt()
            if value in _COMMANDS: self.keys.append(_COMMANDS[value])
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

def wrapper(fn):
    global _screen
    _screen = Screen()
    try: return fn(_screen)
    finally: _screen = None
