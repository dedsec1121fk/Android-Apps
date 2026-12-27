'use strict';
window.addEventListener('message', function bind(e) {
  if (!e.ports.length || e.data !== 'start') return;
  window.removeEventListener('message', bind);
  const channel = e.ports[0];
  const screen = document.getElementById('screen');
  const term = new Terminal({
    scrollback: 1500, fontSize: 14, fontFamily: 'monospace',
    cursorBlink: false, allowProposedApi: false, allowTransparency: false,
    theme: {background:'#171022', foreground:'#f3eaff',cursor:'#d9b3ff',selectionBackground:'#604587'},
    linkHandler: {activate: function() {}}
  });
  const fit = new FitAddon.FitAddon();
  term.loadAddon(fit);
  term.open(screen);
  // Never service clipboard control sequences from program output.
  term.parser.registerOscHandler(52, () => true);
  term.onData(data => channel.postMessage('D'+data));
  function resize() {
    if (screen.clientWidth < 32 || screen.clientHeight < 32) return;
    fit.fit();
    channel.postMessage('R'+term.cols+','+term.rows);
  }
  window.addEventListener('resize',resize);
  if (window.ResizeObserver) new ResizeObserver(resize).observe(screen);
  channel.onmessage = function(event) {
    const op=event.data[0], body=event.data.slice(1);
    if(op==='W') {
      const bytes=atob(body);
      const data=new Uint8Array(bytes.length);
      for(let i=0;i<bytes.length;i++) data[i]=bytes.charCodeAt(i);
      term.write(data,()=>channel.postMessage('A'));
    } else if(op==='F') {
      term.options.fontSize=Number(body); resize(); term.focus();
    } else if(op==='P') term.paste(body);
    else if(op==='C') term.clear();
    else if(op==='S') channel.postMessage('S'+term.getSelection().slice(0,16384));
    else if(op==='T') {
      term.options.theme=JSON.parse(body);
      document.body.style.background=screen.style.background=term.options.theme.background;
    }
  };
  resize(); term.focus(); channel.postMessage('OK');
});
