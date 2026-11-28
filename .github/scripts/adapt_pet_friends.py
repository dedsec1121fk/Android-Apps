"""Android adapters for the original Pet Friends editions, no game-rule changes."""
import ast

def replace(source, cls, name, body):
    tree=ast.parse(source)
    parent=next(n for n in tree.body if isinstance(n,ast.ClassDef) and n.name==cls) if cls else tree
    node=next(n for n in parent.body if isinstance(n,ast.FunctionDef) and n.name==name)
    lines=source.splitlines(keepends=True)
    indent=' '*(node.col_offset+4)
    lines[node.body[0].lineno-1:node.end_lineno]=[indent+l+'\n' for l in body.splitlines()]
    return ''.join(lines)

def adapt(source):
    source=source.replace('import curses,','import dedsec_curses_compat as curses\nimport',1)
    for name in ('_cleanup_previous_audio_session','_write_audio_registry','_remove_audio_registry','_cleanup_legacy_player_processes'):
        source=replace(source,'Sound',name,'return')
    source=replace(source,'Sound','_detect_players',"return {'android':'android'}")
    for name in ('_select_sfx_player','_select_music_player'):
        source=replace(source,'Sound',name,"return 'android'")
    source=replace(source,'Sound','_play_worker',"""if self.muted or self._shutdown:return
with self._sfx_lock:
    if self.muted or self._shutdown:return
    path=self._ensure_effect_file(effect)
    if path and not self.muted and not self._shutdown:
        from dedsec_script_console import play_game_audio
        play_game_audio(path,False)""")
    source=replace(source,'Sound','play',"""if self.muted or self._shutdown:return
if not self.on and not force:return
effect=effect if effect in self.EFFECTS else "confirm"
now=time.monotonic()
if now-self._last_played<0.025 and not force:return
self._last_played=now
workers=[t for t in getattr(self,'_android_sfx_threads',[]) if t.is_alive()]
worker=threading.Thread(target=self._play_worker,args=(effect,),name='dedsec-pet-sfx',daemon=True)
workers.append(worker)
self._android_sfx_threads=workers
worker.start()""")
    source=replace(source,'Sound','start_music',"""if not self.music_on or self.muted or self._shutdown:return False
from dedsec_script_console import play_game_audio
self._music_stop_event.clear()
if self._music_thread is not None and self._music_thread.is_alive():return True
def start():
    path=self._ensure_music_file()
    if path and not self._music_stop_event.is_set() and self.music_on and not self.muted and not self._shutdown:
        play_game_audio(path,True)
self._music_thread=threading.Thread(target=start,name='dedsec-pet-music',daemon=True)
self._music_thread.start()
return True""")
    source=replace(source,'Sound','stop_music',"""self._music_stop_event.set()
from dedsec_script_console import stop_game_audio
stop_game_audio(True)""")
    source=replace(source,'Sound','toggle_mute',"""self.muted=not self.muted
if self.muted:
    self.stop_music()
    from dedsec_script_console import stop_game_audio
    stop_game_audio(False)
elif self.music_on:self.start_music()
return self.muted""")
    source=replace(source,'Sound','shutdown',"""if self._shutdown:return
self._shutdown=True
self._music_stop_event.set()
# WAV generation can still be writing to the game directory after the last
# frame. Wait for our own finite synthesis workers before returning to the
# console, clearing its workspace, or starting another game.
workers=list(getattr(self,'_android_sfx_threads',[]))
if self._music_thread is not None:workers.append(self._music_thread)
for worker in workers:
    if worker is not threading.current_thread():worker.join()
self._android_sfx_threads=[]
self._music_thread=None
self.stop_music()
from dedsec_script_console import stop_game_audio
stop_game_audio(False)""")
    source=replace(source,None,'open_url',"from dedsec_script_console import open_game_url\nreturn open_game_url(url)")
    source=source.replace('32 <= key <= 126 and len(game.input_buffer) < 24','32 <= key <= 0x10ffff and len(game.input_buffer) < 24')
    node=next(n for n in ast.parse(source).body if isinstance(n,ast.FunctionDef) and n.name=='main')
    loop=next(n for n in node.body if isinstance(n,ast.While))
    lines=source.splitlines(keepends=True)
    lines[loop.lineno-1:loop.end_lineno]=['    try:\n']+['    '+l if l.strip() else l for l in lines[loop.lineno-1:loop.end_lineno]]+['    finally:\n','        game.save_game()\n','        game.sound_manager.shutdown()\n','        game.lan_manager.shutdown()\n']
    source=''.join(lines)
    compile(source,'Pet Friends.py','exec')
    return source
