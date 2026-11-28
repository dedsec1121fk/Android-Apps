"""Compatibility names referenced by the original scripts' Android-only patches."""
import dedsec_script_console as console

def clear():
    console._bridge.clearOutput()
def notify(title,text):
    console.notify(title,text)
def timed_input(prompt,timeout):
    return console.timed_input(prompt,timeout)
def secret_input(prompt=""):
    return console.password_line(prompt)
def copy_clipboard(text):
    console.clipboard_set(text)
    return True
