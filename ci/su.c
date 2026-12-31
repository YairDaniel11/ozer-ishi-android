// בדיקה בלבד: su לאמולטור. "su -d" רץ כ-root ומריץ sh לכל חיבור; su רגיל מעביר אליו קלט ופלט.
#include <poll.h>
#include <signal.h>
#include <stddef.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>
static void sig(void (*h)(int)) { struct sigaction x; memset(&x, 0, sizeof x); x.sa_handler = h; x.sa_flags = SA_NOCLDWAIT * (h == SIG_IGN); sigaction(SIGCHLD, &x, 0); }
static void signal_hup(void) { struct sigaction x; memset(&x, 0, sizeof x); x.sa_handler = SIG_IGN; sigaction(SIGHUP, &x, 0); }
int main(int c, char** v) {
    struct sockaddr_un a; memset(&a, 0, sizeof a); a.sun_family = AF_UNIX; strcpy(a.sun_path + 1, "ozsu");
    socklen_t n = offsetof(struct sockaddr_un, sun_path) + 5; int s = socket(AF_UNIX, SOCK_STREAM, 0);
    if (c > 1 && !strcmp(v[1], "-d")) {
        if (bind(s, (struct sockaddr*)&a, n) || listen(s, 8)) return 2;
        signal_hup(); sig(SIG_IGN); if (fork()) { usleep(300000); return 0; } setsid();
        for (;;) { int k = accept(s, 0, 0); if (k < 0) continue; if (!fork()) { sig(SIG_DFL); dup2(k, 0); dup2(k, 1); dup2(k, 2); execl("/system/bin/sh", "sh", (char*)0); _exit(1); } close(k); }
    }
    if (connect(s, (struct sockaddr*)&a, n)) return 1;
    struct pollfd p[2] = {{0, POLLIN, 0}, {s, POLLIN, 0}}; char b[65536];
    for (;;) { poll(p, 2, -1);
        if (p[0].revents) { int r = read(0, b, sizeof b); if (r <= 0) { shutdown(s, SHUT_WR); p[0].fd = -1; } else write(s, b, r); }
        if (p[1].revents) { int r = read(s, b, sizeof b); if (r <= 0) return 0; write(1, b, r); } }
}
