/* One request per connection to our activity's abstract local socket.
 * No TCP listener and no command execution on the Java side. */
#include <sys/socket.h>
#include <sys/un.h>
#include <stddef.h>
#include <string.h>
#include <stdint.h>
#include <arpa/inet.h>
#include <sys/time.h>

static int read_all(int fd, void *target, size_t remaining) {
    unsigned char *p = target;
    while (remaining) {
        ssize_t n=read(fd,p,remaining);
        if(n<0 && errno==EINTR)continue;
        if(n<=0)return -1;
        p+=n;
        remaining-=(size_t)n;
    }
    return 0;
}
// Only text commands consume redirected input. Never wait for the interactive TTY.
static int accepts_pipe(int argc, char **argv) {
    if (argc == 2 && !strcmp(argv[0], "dedsec-api")) { ++argv; --argc; }
    if (argc != 1) return 0;
    const char *cmd = argv[0];
    if (!strncmp(cmd,"termux-",7)) cmd += 7;
    return !strcmp(cmd,"clipboard-set") || !strcmp(cmd,"toast") ||
           !strcmp(cmd,"tts-speak") || !strcmp(cmd,"share") || !strcmp(cmd,"notification");
}
static int api_request(int argc, char **argv) {
    char input[8193], *args[4];
    // Resolve picker output relative to the calling shell, including inside a VT tab.
    int direct=argc==2 && !strcmp(argv[0],"termux-storage-get");
    int via_api=argc==3 && !strcmp(argv[0],"dedsec-api") &&
        (!strcmp(argv[1],"storage-get") || !strcmp(argv[1],"termux-storage-get"));
    if((direct||via_api) && argv[argc-1][0]!='/'){
        if(!getcwd(input,sizeof(input)))return 1;
        size_t used=strlen(input),n=strlen(argv[argc-1]);
        if(!n || used+n+2>sizeof(input))return 2;
        input[used]='/';
        memcpy(input+used+1,argv[argc-1],n+1);
        argv[argc-1]=input;
    }
    if (accepts_pipe(argc,argv) && !isatty(STDIN_FILENO)) {
        size_t used=0;
        while (used < sizeof(input)) {
            ssize_t n=read(STDIN_FILENO,input+used,sizeof(input)-used);
            if (n<0 && errno==EINTR) continue;
            if (n<0) return 1;
            if (!n) break;
            used+=(size_t)n;
        }
        if (used==sizeof(input) || memchr(input,0,used)) {
            fputs("DedSec API: text only, 8192 bytes maximum\n",stderr);
            return 2;
        }
        input[used]=0;
        for(int i=0;i<argc;i++) args[i]=argv[i];
        args[argc++]=input;
        args[argc]=NULL;
        argv=args;
    }
    const char *name=getenv("DEDSEC_SOCKET");
    struct sockaddr_un addr={.sun_family=AF_UNIX};
    if(!name || !*name || strlen(name)>sizeof(addr.sun_path)-2 || argc<1 || argc>48)return 2;
    memcpy(addr.sun_path+1,name,strlen(name));
    int fd=socket(AF_UNIX,SOCK_STREAM|SOCK_CLOEXEC,0);
    if(fd<0 || connect(fd,(struct sockaddr *)&addr,offsetof(struct sockaddr_un,sun_path)+1+strlen(name))) {
        perror("DedSec API");return 1;
    }
    struct ucred peer;
    socklen_t len=sizeof(peer);
    if(getsockopt(fd,SOL_SOCKET,SO_PEERCRED,&peer,&len) || peer.uid!=getuid())return 1;
    struct timeval limit={.tv_sec=45};
    setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&limit,sizeof(limit));
    setsockopt(fd,SOL_SOCKET,SO_SNDTIMEO,&limit,sizeof(limit));
    uint32_t count=htonl((uint32_t)argc);
    if(send_bytes(fd,(unsigned char *)&count,4))return 1;
    for(int i=0;i<argc;i++){
        size_t size=strlen(argv[i]);
        if(size>8192)return 2;
        uint32_t n=htonl((uint32_t)size);
        if(send_bytes(fd,(unsigned char *)&n,4) || send_bytes(fd,(unsigned char *)argv[i],size))return 1;
    }
    unsigned char status,buf[4096];
    if(read_all(fd,&status,1))return 1;
    for(;;){
        ssize_t n=read(fd,buf,sizeof(buf));
        if(n<0 && errno==EINTR)continue;
        if(!n)break;
        if(n<0 || send_bytes(status?2:1,buf,(size_t)n))return 1;
    }
    close(fd);
    return status;
}

/* Live sessions frame input so resize events cannot be confused with typed data. */
static int live_input(int master, unsigned char *buf, size_t capacity) {
    unsigned char header[5];
    if(read_all(0,header,sizeof(header)))return -1;
    unsigned a=header[1]*256u+header[2], b=header[3]*256u+header[4];
    if(header[0]=='R' && a>=2 && b>=2 && a<=512 && b<=512){
        struct winsize size={.ws_row=b,.ws_col=a};
        return ioctl(master,TIOCSWINSZ,&size);
    }
    if(header[0]!='D' || a || !b || b>capacity || read_all(0,buf,b))return -1;
    return (int)b;
}
