"""Restore translated executable tokens from the pinned English original."""
import ast,base64,zlib,tokenize,io,token

def modules(source):
    n=next(n for n in ast.parse(source).body if isinstance(n,ast.Assign) and any(isinstance(k,ast.Name) and k.id=='_EMBED' for k in n.targets))
    return n,{k:zlib.decompress(base64.b64decode(v,validate=True)).decode('utf-8') for k,v in ast.literal_eval(n.value).items()}

def recover(english,greek):
    # Use original executable tokens and literals by default. Only direct
    # display/prompt constants can be transferred; machine keys remain English.
    display=set()
    lines=english.splitlines(keepends=True)
    def col(line,byte):return len(lines[line-1].encode('utf-8')[:byte].decode('utf-8'))
    for n in ast.walk(ast.parse(english)):
        if not isinstance(n,ast.Call):continue
        name=n.func.id if isinstance(n.func,ast.Name) else ''
        args=n.args if name in ('print','input','pause') else n.args[3:4] if name=='curses_safe_addstr' else []
        for a in args:
            if isinstance(a,ast.Constant) and isinstance(a.value,str):display.add((a.lineno,col(a.lineno,a.col_offset)))
    ignore={tokenize.COMMENT,tokenize.NL,tokenize.NEWLINE,tokenize.INDENT,tokenize.DEDENT,tokenize.ENDMARKER}
    def toks(s):return [t for t in tokenize.generate_tokens(io.StringIO(s).readline) if t.type not in ignore]
    a,b=toks(english),toks(greek)
    if len(a)!=len(b):raise ValueError('Translated token count mismatch')
    edits=[];offsets=[0]
    for line in lines:offsets.append(offsets[-1]+len(line))
    for x,y in zip(a,b):
        if x.type!=y.type or (x.type==tokenize.OP and x.string!=y.string):raise ValueError('Translated token structure mismatch')
        if x.type==tokenize.STRING and x.start in display:
            try:v=ast.literal_eval(y.string)
            except (SyntaxError,ValueError):continue
            if isinstance(v,str) and v!=ast.literal_eval(x.string) and any('\u0370'<=c<='\u03ff' for c in v):
                edits.append((offsets[x.start[0]-1]+x.start[1],offsets[x.end[0]-1]+x.end[1],repr(v)))
    for start,end,text in reversed(edits):english=english[:start]+text+english[end:]
    return english,len(edits)

def adapt(source,english_source=None):
    n,original=modules(source)
    if len(original)!=45:raise ValueError('Unexpected arcade module inventory')
    if english_source is not None:
        n,base=modules(english_source)
        normalized={k.replace('haΌχιi','hanoi'):v for k,v in original.items()}
        if set(base)!=set(normalized):raise ValueError('Greek module inventory mismatch')
        output={};count=0
        for key,en in base.items():
            repaired,edits=recover(en,normalized[key]);output[key]=repaired;count+=edits
        print('[ARCADE] retained Greek display strings:',count,flush=True)
        source=english_source
    else:output=original
    for key,text in output.items():
        text=text.replace('import curses\n','import dedsec_curses_compat as curses\n')
        compile(text,key,'exec');output[key]=text
    packed={k:base64.b64encode(zlib.compress(v.encode('utf-8'),9)).decode('ascii') for k,v in output.items()}
    lines=source.splitlines(keepends=True)
    lines[n.lineno-1:n.end_lineno]=['_EMBED = '+repr(packed)+'\n']
    source=''.join(lines)
    old='    _bootstrap()\n    if "--selftest" in sys.argv:\n        raise SystemExit(_internal_selftest())\n    import launcher\n    launcher.menu()'
    new='''    _bootstrap()
    try:
        if "--selftest" in sys.argv:
            raise SystemExit(_internal_selftest())
        import launcher
        launcher.menu()
    finally:
        for name in _EMBED:
            loaded=sys.modules.get(name)
            if isinstance(getattr(loaded,"__loader__",None),_EmbedFinder):sys.modules.pop(name,None)
        sys.meta_path[:]=[finder for finder in sys.meta_path if not isinstance(finder,_EmbedFinder)]'''
    if old not in source:raise ValueError('Arcade entrypoint changed')
    source=source.replace(old,new,1)
    compile(source,'Terminal Arcade.py','exec')
    return source
