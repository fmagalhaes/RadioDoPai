/* Resolve hostnames through the Android app's system resolver. The abstract
 * socket is private to the app UID and the reply contains only IP addresses. */
#define _GNU_SOURCE
#include <arpa/inet.h>
#include <dlfcn.h>
#include <errno.h>
#include <netdb.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <sys/un.h>
#include <unistd.h>

typedef int (*Resolve)(const char *, const char *, const struct addrinfo *, struct addrinfo **);

static int transfer(int fd, void *data, size_t size, int sending) {
    unsigned char *p = data;
    while (size) {
        ssize_t n = sending ? send(fd, p, size, MSG_NOSIGNAL) : recv(fd, p, size, 0);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return -1;
        p += n;
        size -= (size_t)n;
    }
    return 0;
}

__attribute__((visibility("default"))) int getaddrinfo(const char *node, const char *service,
        const struct addrinfo *hints, struct addrinfo **result) {
    Resolve original = (Resolve)dlsym(RTLD_NEXT, "getaddrinfo");
    if (!original) return EAI_SYSTEM;
    const char *socket_name = getenv("RADIO_DNS_SOCKET");
    if (!socket_name || !node || (hints && (hints->ai_flags & AI_NUMERICHOST))) {
        return original(node, service, hints, result);
    }
    struct addrinfo numeric = {0};
    if (hints) numeric = *hints;
    numeric.ai_flags = (numeric.ai_flags & ~AI_ADDRCONFIG) | AI_NUMERICHOST;
    int direct = original(node, service, &numeric, result);
    if (direct == 0) return 0;
    if (direct != EAI_NONAME) return direct;

    size_t name_length = strlen(socket_name), length = strlen(node);
    struct sockaddr_un address = {.sun_family = AF_UNIX};
    if (name_length >= sizeof(address.sun_path) - 1 || length == 0 || length > 253) return EAI_NONAME;
    memcpy(address.sun_path + 1, socket_name, name_length);
    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) return EAI_AGAIN;
    struct timeval timeout = {.tv_sec = 10};
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
    uint16_t wire_length = htons((uint16_t)length);
    unsigned char count;
    int status = EAI_AGAIN;
    struct addrinfo *head = NULL;
    struct addrinfo **tail = &head;
    if (connect(fd, (struct sockaddr *)&address, (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + name_length)) != 0
            || transfer(fd, &wire_length, sizeof(wire_length), 1) != 0
            || transfer(fd, (void *)node, length, 1) != 0
            || transfer(fd, &count, 1, 0) != 0 || count > 32) goto done;
    status = EAI_NONAME;
    for (unsigned int i = 0; i < count; ++i) {
        unsigned char size, bytes[16];
        char host[INET6_ADDRSTRLEN];
        if (transfer(fd, &size, 1, 0) != 0 || (size != 4 && size != 16)
                || transfer(fd, bytes, size, 0) != 0) {
            status = EAI_AGAIN;
            goto done;
        }
        if (!inet_ntop(size == 4 ? AF_INET : AF_INET6, bytes, host, sizeof(host))) continue;
        struct addrinfo *part = NULL;
        int rc = original(host, service, &numeric, &part);
        if (rc != 0) continue;
        *tail = part;
        while (*tail) tail = &(*tail)->ai_next;
    }
    if (head) {
        if (hints && (hints->ai_flags & AI_CANONNAME)) {
            char *canonical = strdup(node);
            if (!canonical) { status = EAI_MEMORY; goto done; }
            free(head->ai_canonname);
            head->ai_canonname = canonical;
        }
        status = 0;
    }
done:
    close(fd);
    if (status == 0) *result = head;
    else if (head) freeaddrinfo(head);
    return status;
}
