'use strict';
window.addEventListener('message', function bind(e) {
  if (!e.ports.length || e.data !== 'start') return;
  window.removeEventListener('message', bind);
  const channel = e.ports[0];
  const screen = document.getElementById('screen');
  const term = new Terminal({
    scrollback: 5000, fontSize: 14, fontFamily: 'monospace',
    cursorBlink: false, cursorStyle: "block", scrollOnUserInput: true, allowProposedApi: false, allowTransparency: true,
    theme: {background:'#000000', foreground:'#f2f2f2',cursor:'#d9b3ff',selectionBackground:'#604587'},
    linkHandler: {activate: function() {}}
  });
  const fit = new FitAddon.FitAddon();
  term.loadAddon(fit);
  term.open(screen);
  const input = term.textarea;
  if (input) {
    input.setAttribute("autocapitalize", "off");
    input.setAttribute("autocomplete", "off");
    input.setAttribute("autocorrect", "off");
    input.spellcheck = false;
    input.setAttribute("enterkeyhint", "enter");
  }
  screen.addEventListener("click", () => term.focus());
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
  // Search rendered cells, including wrapped lines. Wide characters occupy two
  // columns, while combined characters can have several UTF-16 code units.
  let lastFind=null;
  function find(text,step) {
    const buffer=term.buffer.active;
    if(!text) { lastFind=null; term.clearSelection(); return; }
    const limit=lastFind && lastFind.text===text ? lastFind.pos : (step>0?-1:Infinity);
    let first=null,last=null,choice=null;
    for(let row=0; row<buffer.length;) {
      const start=row;
      let line='';
      const positions=[];
      do {
        const part=buffer.getLine(row);
        if(!part) break;
        for(let x=0;x<part.length;x++) {
          const cell=part.getCell(x);
          if(!cell || !cell.getWidth()) continue;
          const str=cell.getChars()||' ';
          const pos=row*term.cols+x;
          for(let k=0;k<str.length;k++)positions.push([pos,pos+cell.getWidth()]);
          line+=str;
        }
        row++;
      } while(row<buffer.length && buffer.getLine(row).isWrapped);
      if(row===start) break;
      for(let index=line.indexOf(text);index!==-1;index=line.indexOf(text,index+1)) {
        const pos=positions[index][0];
        const hit={text,pos,length:positions[index+text.length-1][1]-pos};
        if(!first) first=hit;
        last=hit;
        if(step>0 && pos>limit && !choice)choice=hit;
        if(step<0 && pos<limit)choice=hit;
      }
    }
    lastFind=choice||(step>0?first:last);
    if(!lastFind){ term.clearSelection(); channel.postMessage('MISS'); return; }
    const y=Math.floor(lastFind.pos/term.cols);
    term.scrollToLine(Math.max(0,y-Math.floor(term.rows/2)));
    term.select(lastFind.pos%term.cols,y,lastFind.length);
  }
  channel.onmessage = function(event) {
    const op=event.data[0], body=event.data.slice(1);
    if(op==='W') {
      const bytes=atob(body);
      const data=new Uint8Array(bytes.length);
      for(let i=0;i<bytes.length;i++) data[i]=bytes.charCodeAt(i);
      term.write(data,()=>channel.postMessage('A'));
    } else if(op==='K') {resize();term.focus();
    } else if(op==='F') {
      term.options.fontSize=Number(body); resize(); term.focus();
    } else if(op==='P') term.paste(body);
    else if(op==='C') {lastFind=null;term.clear();}
    else if(op==='<' || op==='>') find(body,op==='>'?1:-1);
    else if(op==='S') channel.postMessage('S'+term.getSelection().slice(0,16384));
    else if(op==='T') {
      const settings=JSON.parse(body);
      term.options.theme=settings.theme;
      term.options.cursorStyle=settings.cursorStyle;
      term.options.scrollback=settings.scrollback;
      document.documentElement.style.background=document.body.style.background=screen.style.background=term.options.theme.background;
    }
  };
  resize(); term.focus(); channel.postMessage('OK');
});
