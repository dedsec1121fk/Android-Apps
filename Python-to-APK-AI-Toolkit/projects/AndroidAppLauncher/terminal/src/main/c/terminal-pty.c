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
int main(void) {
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
    mode.c_lflag &= ~(ECHO|ECHONL);
    mode.c_lflag |= ICANON|ISIG;
    if (tcsetattr(slave,TCSANOW,&mode) || ioctl(slave,TIOCSWINSZ,&size))
        return init_error("tty");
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
        execl("/system/bin/sh","sh","-i",(char *)NULL);
#else
        execl("/bin/sh","sh","-i",(char *)NULL);
#endif
        _exit(125);
    }
    close(slave);
    signal(SIGPIPE,SIG_IGN);
    struct pollfd fds[]={{master,POLLIN,0},{STDIN_FILENO,POLLIN,0}};
    unsigned char bytes[4096];
    for (;;) {
        int r=poll(fds,2,-1);
        if (r<0 && errno==EINTR) continue;
        if (r<0) break;
        if (fds[0].revents) {
            ssize_t n=read(master,bytes,sizeof(bytes));
            if (n<0 && errno==EINTR) continue;
            if (n<=0 || send_bytes(1,bytes,(size_t)n)) break;
        }
        if (fds[1].revents) {
            ssize_t n=read(0,bytes,sizeof(bytes));
            if (n<0 && errno==EINTR) continue;
            if (n<=0 || send_bytes(master,bytes,(size_t)n)) break;
        }
    }
    close(master);
    int status=0;
    while(waitpid(pid,&status,0)<0) if(errno!=EINTR)return 1;
    return WIFEXITED(status)?WEXITSTATUS(status):1;
}
