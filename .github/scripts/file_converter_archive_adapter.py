def handle_extraction(stdscr, in_path, out_folder_path, in_ext):
    import bz2, gzip, os, pathlib, shutil, stat, tarfile, tempfile, zipfile
    limit=256*1024*1024
    max_members=4096
    src=pathlib.Path(in_path)
    root=pathlib.Path(out_folder_path).resolve()
    root.mkdir(parents=True,exist_ok=True)
    if not src.is_file():raise ValueError('Input archive missing')
    stage=pathlib.Path(tempfile.mkdtemp(prefix='.extract-',dir=root))
    total=0;count=0
    def target(name):
        nonlocal count
        count+=1
        if count>max_members:raise ValueError('Too many archive members')
        if '\\' in name or '\x00' in name:raise ValueError('Invalid archive member')
        p=pathlib.PurePosixPath(name)
        if p.is_absolute() or '..' in p.parts or (p.parts and ':' in p.parts[0]):raise ValueError('Unsafe archive member')
        dest=stage.joinpath(*p.parts)
        if dest==stage:raise ValueError('Empty archive member')
        return dest
    def copy_stream(stream,dest,size=None):
        nonlocal total
        if size is not None and (size<0 or size>limit-total):raise ValueError('Archive exceeds extraction limit')
        dest.parent.mkdir(parents=True,exist_ok=True)
        with dest.open('xb') as out:
            while True:
                block=stream.read(64*1024)
                if not block:break
                total+=len(block)
                if total>limit:raise ValueError('Archive exceeds extraction limit')
                out.write(block)
    try:
        if in_ext=='.zip':
            with zipfile.ZipFile(src) as archive:
                for info in archive.infolist():
                    dest=target(info.filename)
                    kind=stat.S_IFMT(info.external_attr>>16)
                    if kind not in (0,stat.S_IFREG,stat.S_IFDIR):raise ValueError('Special archive members unsupported')
                    if info.is_dir():dest.mkdir(parents=True,exist_ok=True)
                    else:
                        with archive.open(info) as stream:copy_stream(stream,dest,info.file_size)
        elif in_ext=='.tar' or (in_ext in ('.gz','.bz2') and src.name.lower().endswith(('.tar.gz','.tar.bz2'))):
            with tarfile.open(src,'r:*') as archive:
                for info in archive:
                    if info.name in ('.','./') and info.isdir():continue
                    dest=target(info.name)
                    if info.isdir():dest.mkdir(parents=True,exist_ok=True)
                    elif info.isfile():
                        with archive.extractfile(info) as stream:copy_stream(stream,dest,info.size)
                    else:raise ValueError('Special archive members unsupported')
        elif in_ext in ('.gz','.bz2'):
            opener=gzip.open if in_ext=='.gz' else bz2.open
            with opener(src,'rb') as stream:copy_stream(stream,target(src.stem))
        else:raise ValueError('Unsupported archive format')
        name=src.stem+'_extracted';dest=root/name;i=2
        while dest.exists():dest=root/(name+'_'+str(i));i+=1
        stage.rename(dest)
        from dedsec_script_console import publish_extraction
        return publish_extraction(dest)
    finally:
        if stage.exists():shutil.rmtree(stage,ignore_errors=True)
