/* Unprivileged PTY bridge. No socket, inherited command or launch arguments.
 * The Android app supplies stdin and consumes stdout through ProcessBuilder. */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/ioctl.h>
#include <sys/prctl.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>

static int send_bytes(int fd, const unsigned char *p, size_t n) {
    while (n) {
        ssize_t count = write(fd, p, n);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) return -1;
        p += count;
        n -= (size_t)count;
    }
    return 0;
}
static int init_error(const char *where) {
    perror(where);
    return 125;
}
#include "terminal-api.h"
int main(int argc, char **argv) {
    const char *name=strrchr(argv[0],'/');
    name=name?name+1:argv[0];
    if(!strcmp(name,"dedsec-hash")){
#ifdef __ANDROID__
        argv[0]=(char *)"sha256sum";
        execv("/system/bin/sha256sum",argv);
#else
        execv("/usr/bin/sha256sum",argv);
#endif
        return 1;
    }
    if(!strcmp(name,"pip") || !strcmp(name,"pip3")){
        const char *prefix=getenv("PREFIX");
        if(!prefix || argc<1 || argc>8192)return 2;
        char path[4096];
        int n=snprintf(path,sizeof(path),"%s/bin/python",prefix);
        if(n<0 || (size_t)n>=sizeof(path))return 2;
        char **args=calloc((size_t)argc+3,sizeof(*args));
        if(!args)return 1;
        args[0]=path;args[1]=(char *)"-m";args[2]=(char *)"pip";
        for(int i=1;i<argc;i++)args[i+2]=argv[i];
        execv(path,args);
        perror("pip");free(args);return 1;
    }
    if(!strcmp(name,"pkg") || !strcmp(name,"apt") || !strcmp(name,"apt-get") || !strcmp(name,"apt-cache")
        || !strcmp(name,"dpkg") || !strcmp(name,"dpkg-query")){
        if(setenv("DEDSEC_FRONTEND",name,1)<0)return 1;
        const char *prefix=getenv("PREFIX");
        if(!prefix || argc<1 || argc>8192)return 2;
        char python[4096],script[4096];
        int n=snprintf(python,sizeof(python),"%s/bin/python",prefix);
        int m=snprintf(script,sizeof(script),"%s/share/dedsec/repository.py",prefix);
        if(n<0 || (size_t)n>=sizeof(python) || m<0 || (size_t)m>=sizeof(script))return 2;
        char **args=calloc((size_t)argc+4,sizeof(*args));
        if(!args)return 1;
        // Use the same signed interpreter and library paths as interactive Python.
        unsetenv("LD_PRELOAD");
        unsetenv("PYTHONPATH");unsetenv("PYTHONINSPECT");unsetenv("PYTHONSTARTUP");
        if(setenv("PYTHONHOME",prefix,1)<0)return 1;
        args[0]=python;args[1]=(char *)"-s";args[2]=(char *)"-S";args[3]=script;
        for(int i=1;i<argc;i++)args[i+3]=argv[i];
        execv(python,args);
        perror("pkg");free(args);return 1;
    }
    if(!strncmp(name,"termux-",7) || !strncmp(name,"dedsec-",7)){
        argv[0]=(char *)name;
        return api_request(argc,argv);
    }
    if(argc>1)return api_request(argc-1,argv+1);
    int live=getenv("DEDSEC_LIVE")!=NULL;
    int master = open("/dev/ptmx", O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (master < 0) return init_error("ptmx");
    int unlocked = 0;
    unsigned number = 0;
    if (ioctl(master,TIOCSPTLCK,&unlocked) || ioctl(master,TIOCGPTN,&number))
        return init_error("pty");
    char path[64];
    snprintf(path, sizeof(path), "/dev/pts/%u", number);
    int slave = open(path, O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (slave < 0) return init_error("pts");
    struct winsize size = {.ws_row=24,.ws_col=80};
    struct termios mode;
    if (tcgetattr(slave,&mode)) return init_error("termios");
    if(!live)mode.c_lflag &= ~(ECHO|ECHONL);
    mode.c_lflag |= ICANON|ISIG;
    if (tcsetattr(slave,TCSANOW,&mode) || ioctl(slave,TIOCSWINSZ,&size))
        return init_error("tty");
    int flags=fcntl(master,F_GETFL);
    if(flags<0 || fcntl(master,F_SETFL,flags|O_NONBLOCK)<0)return init_error("fcntl");
    pid_t parent=getpid(), pid=fork();
    if (pid<0) return init_error("fork");
    if (pid==0) {
        close(master);
        if (prctl(PR_SET_PDEATHSIG,SIGHUP,0,0,0) || getppid()!=parent ||
            setsid()<0 || ioctl(slave,TIOCSCTTY,0)<0) _exit(125);
        for (int i=0;i<3;i++) if (dup2(slave,i)<0) _exit(125);
        if(slave>2)close(slave);
        signal(SIGINT,SIG_DFL);
        signal(SIGPIPE,SIG_DFL);
        signal(SIGHUP,SIG_DFL);
#ifdef __ANDROID__
        const char *bash=getenv("DEDSEC_BASH"), *rc=getenv("ENV");
        if(bash && rc){
            const char *runtime=getenv("DEDSEC_SHELL_RUNTIME");
            if(runtime && setenv("LD_PRELOAD",runtime,1)<0)_exit(125);
            if(live)execl(bash,"bash","--noprofile","--rcfile",rc,"-i",(char *)NULL);
            else execl(bash,"bash","--noprofile","--rcfile",rc,"--noediting","-i",(char *)NULL);
            perror("bash");
        }
        execl("/system/bin/sh","sh","-i",(char *)NULL);
#else
        execl("/bin/sh","sh","-i",(char *)NULL);
#endif
        _exit(125);
    }
    close(slave);
    signal(SIGPIPE,SIG_IGN);
    struct pollfd fds[]={{master,POLLIN,0},{STDIN_FILENO,POLLIN,0}};
    // A program may write a large response before consuming the rest of a
    // paste. Drain the PTY while waiting for input space, one frame at a time.
    unsigned char bytes[4096],input[16384];
    size_t pending=0,offset=0;
    for (;;) {
        fds[0].events=POLLIN|(pending?POLLOUT:0);
        fds[1].fd=pending?-1:STDIN_FILENO;
        int r=poll(fds,2,-1);
        if (r<0 && errno==EINTR) continue;
        if (r<0) break;
        if (fds[0].revents & (POLLIN|POLLERR|POLLHUP|POLLNVAL)) {
            ssize_t n=read(master,bytes,sizeof(bytes));
            if (n<0 && (errno==EINTR||errno==EAGAIN)) continue;
            if (n<=0 || send_bytes(1,bytes,(size_t)n)) break;
        }
        if (pending && (fds[0].revents & POLLOUT)) {
            ssize_t n=write(master,input+offset,pending);
            if(n<0 && (errno==EINTR||errno==EAGAIN))continue;
            if(n<=0)break;
            offset+=(size_t)n;
            pending-=(size_t)n;
        }
        if (fds[1].revents) {
            ssize_t n=live?live_input(master,input,sizeof(input)):read(0,input,sizeof(input));
            if(!live && n<0 && errno==EINTR)continue;
            if(n<0 || (!live && !n))break;
            offset=0;
            pending=(size_t)n;
        }
    }
    close(master);
    int status=0;
    while(waitpid(pid,&status,0)<0) if(errno!=EINTR)return 1;
    return WIFEXITED(status)?WEXITSTATUS(status):1;
}
