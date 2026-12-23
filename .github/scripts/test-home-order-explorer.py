"""Run production comparator and checksum parser against isolated Java fixtures."""
import pathlib, subprocess, tempfile
base=pathlib.Path('Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher')
home=(base/'app/src/main/java/com/dedsec/applauncher/HomeActivity.java').read_text()
assert 'R.string.built_in_marker' not in home
order=next(line for line in home.splitlines() if 'allHome.sort(' in line)
source=(base/'explorer/src/main/java/com/dedsec/fileexplorer/ExplorerActivity.java').read_text()
parse=source[source.index('    static String expectedHash('):source.index('    private void inspectDigest(')]
with tempfile.TemporaryDirectory() as work:
    path=pathlib.Path(work)/'GridChecks.java'
    path.write_text('import java.util.*; class GridChecks {\n'+parse+r'''
    record Item(String pkg){}
    public static void main(String[] args) {
        var allHome=new ArrayList<>(List.of(new Item("z"),new Item("folder:Y"),new Item("a"),new Item("folder:X")));
        '''+order+r'''
        if(!allHome.stream().map(Item::pkg).toList().equals(List.of("folder:Y","folder:X","z","a")))throw new AssertionError();
        String a="a".repeat(64),b="b".repeat(64),name="my file.apk";
        if(!expectedHash(a,name).equals(a))throw new AssertionError();
        if(!expectedHash(b+"  unrelated\n"+a+" *"+name+"\r\n",name).equals(a))throw new AssertionError();
        if(!expectedHash(a+"  "+name+"\n"+b+"  "+name,name).isEmpty())throw new AssertionError();
        if(!expectedHash(a+"  other.apk",name).isEmpty())throw new AssertionError();
    }
}''')
    subprocess.run(['java',str(path)],check=True)
