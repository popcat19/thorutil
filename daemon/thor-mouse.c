// SPDX-License-Identifier: Apache-2.0
// Purpose: Bridge the gamepad and native pointer on AYN Thor.
// Reads the virtual Xbox pad from com.odin.mapping. While active it grabs the pad,
// drives a uinput mouse, and re-emits unconsumed input on a passthrough clone.

#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <math.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/file.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#define PAD_NAME "Xbox Wireless Controller"
#define MOUSE_NAME "ThorUtil Mouse"
#define PASS_NAME "ThorUtil Gamepad"
#define AYN_NAME "gpio-keys"
#define AYN_SCAN 194
// The re-sent AYN tap keeps the gpio-keys name (so gpio-keys.kl applies) but a
// distinct id, so the app's key filter lets it through.
#define AYN_VENDOR 0x2020
#define AYN_PRODUCT 0x7431
#define AXIS_MAX 32767.0
#define POINTER_LIMIT_SCALE 3.2
#define HOLD_RADIUS 0.25
#define HOLD_DELAY_MS 128
#define HOLD_FULL_MS 768
#define SCROLL_MAX 240.0
#define TICK_MS 8
#define DOUBLE_MS 300
#define POINTER_ICON_NULL 0
#define POINTER_ICON_DEFAULT 1000
#define POINTER_ICON_TX 35
#define IDLE_REHIDE_MS 3000
#define NBITS(x) ((((x) - 1) / (8 * sizeof(long))) + 1)
#define TEST_BIT(b, a) (((a)[(b) / (8 * sizeof(long))] >> ((b) % (8 * sizeof(long)))) & 1)

static double deadzone = 0.02;
static double pointer_speed = 1000.0;
static double scroll_speed = SCROLL_MAX;
static int rotate_dpad = 0;
static int dpad_arrows = 0;
static int pass_face_buttons = 0;
static int ignore_touch_focus = 0;
static int idle_hide_ms = 0;
static const char *state_path = "/data/local/tmp/thorutil-mouse.state";
static const char *lock_path = "/data/local/tmp/thorutil-mouse.lock";
static const char *pointer_lock_path = "/data/local/tmp/thorutil-pointer.lock";
static const char *trackpad_lock_path = "/data/local/tmp/thorutil-trackpad.lock";
static const char *suspend_path = "/data/local/tmp/thorutil-mouse.suspend";
static const char *cmd_path = "/data/local/tmp/thorutil-mouse.cmd";
static const char *tap_path = "/data/local/tmp/thorutil-mouse.tap";
static const char *touch_path = "/data/local/tmp/thorutil-touch";
static const char *rotation_path = "/data/local/tmp/thorutil-rotation";
// Top panel is fts_ts (display 0), bottom is fts_ts_3 (display 4).
static const char *touch_names[2] = {"fts_ts", "fts_ts_3"};

static volatile sig_atomic_t quit_flag;
static volatile sig_atomic_t toggle_flag;
static volatile sig_atomic_t suspend_flag;

struct stick_state {
    double x, y, radius, speed;
    long held_ms;
};

struct bridge {
    int pad, mouse, pass, ayn_fd, ayn_uinput, keyboard, pointer_lock;
    int active;
    int ayn;
    int back_held;
    unsigned char routed[KEY_CNT];
    int ax[ABS_CNT];
    long sel_at;
    int want_toggle;
    int suspended, resume_active;
    struct stick_state left, right;
    int carry_rotation, sticks_dropped;
    double acc_x, acc_y, acc_w, acc_h;
    int held[5];
    int dpad_out[4];
    unsigned int arrow_sources[4];
    int arrow_hat[2];
    int shared_select;
    int hat_out[2];
    int bottom;
    // focus.current: the newer of the last touched screen and the last app focus action.
    // Mouse mode starts on it.
    int focus;
    pid_t mover;
    int touch_fd[2];
    int last_touch_disp;
    long last_touch_ms;
    long last_mouse_ms;
    // 0 = visible, 1 = hidden once, 2 = hidden + re-asserted once (for fading video HUDs).
    int cursor_hidden;
    long hidden_at_ms;
    // ROTATION_0=0, ROTATION_90=1, ROTATION_180=2, ROTATION_270=3; [0]=top, [1]=bottom.
    int rotation[2];
};

static long now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000L + ts.tv_nsec / 1000000L;
}

// The app turns these into toast + haptic feedback. Double-fork so children never stay
// as zombies while the main loop is parked in poll(-1).
static void notify(const char *event) {
    pid_t pid = fork();
    if (pid == 0) {
        pid_t g = fork();
        if (g == 0) {
            int nul = open("/dev/null", O_RDWR);
            if (nul >= 0) { dup2(nul, 1); dup2(nul, 2); if (nul > 2) close(nul); }
            execl("/system/bin/am", "am", "broadcast", "-a", "dev.popcat19.thorutil.EVENT", "-p",
                  "dev.popcat19.thorutil", "--es", "event", event, (char *)NULL);
            _exit(127);
        }
        _exit(0);
    }
    if (pid > 0) waitpid(pid, NULL, 0);
}

// Calls IInputManager.setPointerIconType(icon) via binder without destroying the uinput
// mouse device (preserves cursor position and avoids waking video player controls).
static void set_pointer_icon(int icon) {
    pid_t pid = fork();
    if (pid == 0) {
        pid_t g = fork();
        if (g == 0) {
            char tx[16], id[16];
            snprintf(tx, sizeof tx, "%d", POINTER_ICON_TX);
            snprintf(id, sizeof id, "%d", icon);
            int nul = open("/dev/null", O_RDWR);
            if (nul >= 0) { dup2(nul, 1); dup2(nul, 2); if (nul > 2) close(nul); }
            execl("/system/bin/service", "service", "call", "input", tx, "i32", id, (char *)NULL);
            _exit(127);
        }
        _exit(0);
    }
    if (pid > 0) waitpid(pid, NULL, 0);
}

static void mouse_activity(struct bridge *b) {
    b->last_mouse_ms = now_ms();
    if (b->cursor_hidden) {
        b->cursor_hidden = 0;
        b->hidden_at_ms = 0;
        set_pointer_icon(POINTER_ICON_DEFAULT);
    }
}

static int mouse_btns_held(const struct bridge *b) {
    for (int i = 0; i < 5; i++)
        if (b->held[i]) return 1;
    return 0;
}

static void on_term(int s) { (void)s; quit_flag = 1; }
static void on_usr1(int s) { (void)s; toggle_flag = 1; }
static void on_usr2(int s) { (void)s; suspend_flag = 1; }

static void emit(int fd, int type, int code, int val) {
    struct input_event ev;
    memset(&ev, 0, sizeof(ev));
    ev.type = type;
    ev.code = code;
    ev.value = val;
    if (write(fd, &ev, sizeof(ev)) < 0 && errno != EAGAIN) perror("write");
}

static void write_atomic(const char *path, const char *buf, int len) {
    if (len <= 0) return;
    char tmp[128];
    snprintf(tmp, sizeof tmp, "%s.tmp", path);
    int fd = open(tmp, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0666);
    if (fd < 0) return;
    ssize_t wr = write(fd, buf, (size_t)len);
    close(fd);
    if (wr == len) {
        chmod(tmp, 0666);
        rename(tmp, path);
    } else {
        unlink(tmp);
    }
}

static void write_state(const struct bridge *b) {
    char buf[32];
    int len = snprintf(buf, sizeof buf, "%d %d %d 1\n", b->active, (int)getpid(), b->suspended && b->resume_active);
    write_atomic(state_path, buf, len);
}

// vendor 0 matches any id.
static int find_dev(const char *want, int vendor) {
    DIR *d = opendir("/dev/input");
    if (!d) return -1;
    struct dirent *e;
    int found = -1;
    while ((e = readdir(d)) && found < 0) {
        if (strncmp(e->d_name, "event", 5)) continue;
        char path[64], name[128] = {0};
        snprintf(path, sizeof(path), "/dev/input/%s", e->d_name);
        int fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        if (fd < 0) continue;
        struct input_id id;
        if (ioctl(fd, EVIOCGNAME(sizeof(name) - 1), name) >= 0 && !strcmp(name, want) &&
            (!vendor || (ioctl(fd, EVIOCGID, &id) >= 0 && id.vendor == vendor)))
            found = fd;
        else
            close(fd);
    }
    closedir(d);
    return found;
}

static int block_top_touch(int track) {
    int fd = find_dev(touch_names[0], 0);
    if (fd < 0) return 1;
    // Avoid interrupting an existing touch that Android has already received.
    unsigned long keys[NBITS(KEY_CNT)] = {0};
    if (ioctl(fd, EVIOCGKEY(sizeof(keys)), keys) < 0 || TEST_BIT(BTN_TOUCH, keys) ||
        ioctl(fd, EVIOCGRAB, 1) < 0) {
        close(fd);
        return 1;
    }
    struct input_absinfo x, y;
    if (track && (ioctl(fd, EVIOCGABS(ABS_MT_POSITION_X), &x) < 0 ||
                  ioctl(fd, EVIOCGABS(ABS_MT_POSITION_Y), &y) < 0 || x.maximum <= 0 || y.maximum <= 0)) {
        close(fd);
        return 1;
    }
    puts("ready");
    if (track) printf("%d %d\n", x.maximum, y.maximum);
    fflush(stdout);
    int slot = 0, active[32] = {0}, px[32] = {0}, py[32] = {0};
    struct pollfd fds[] = {{.fd = STDIN_FILENO, .events = POLLIN}, {.fd = fd, .events = POLLIN}};
    struct input_event events[32];
    for (;;) {
        int result = poll(fds, 2, -1);
        if (result < 0 && errno == EINTR) continue;
        if (result < 0 || fds[0].revents || (fds[1].revents & (POLLERR | POLLHUP | POLLNVAL))) break;
        ssize_t count = read(fd, events, sizeof(events));
        if (count == 0 || (count < 0 && errno != EAGAIN && errno != EINTR)) break;
        if (!track) continue;
        for (int i = 0; i < count / (int)sizeof(*events); i++) {
            const struct input_event *ev = &events[i];
            if (ev->type == EV_ABS) {
                if (ev->code == ABS_MT_SLOT) slot = ev->value;
                if (slot < 0 || slot >= 32) goto disconnected;
                if (ev->code == ABS_MT_TRACKING_ID) active[slot] = ev->value >= 0;
                if (ev->code == ABS_MT_POSITION_X) px[slot] = ev->value;
                if (ev->code == ABS_MT_POSITION_Y) py[slot] = ev->value;
            } else if (ev->type == EV_SYN && ev->code == SYN_DROPPED) {
                goto disconnected;
            } else if (ev->type == EV_SYN && ev->code == SYN_REPORT) {
                for (int j = 0; j < 32; j++) if (active[j]) printf("%d %d %d ", j, px[j], py[j]);
                putchar('\n');
                if (fflush(stdout) != 0) goto disconnected;
            }
        }
    }
disconnected:
    close(fd);
    return 0;
}

static int finish_dev(int fd, const char *name, struct input_id id) {
    struct uinput_setup us;
    memset(&us, 0, sizeof(us));
    snprintf(us.name, sizeof(us.name), "%s", name);
    us.id = id;
    if (ioctl(fd, UI_DEV_SETUP, &us) < 0 || ioctl(fd, UI_DEV_CREATE) < 0) {
        perror("uinput create");
        close(fd);
        return -1;
    }
    return fd;
}

static int make_mouse(void) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) return -1;
    static const int keys[] = {BTN_LEFT, BTN_RIGHT, BTN_MIDDLE, BTN_SIDE, BTN_EXTRA};
    static const int rels[] = {REL_X, REL_Y, REL_WHEEL, REL_HWHEEL};
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    for (size_t i = 0; i < sizeof(keys) / sizeof(*keys); i++) ioctl(fd, UI_SET_KEYBIT, keys[i]);
    ioctl(fd, UI_SET_EVBIT, EV_REL);
    for (size_t i = 0; i < sizeof(rels) / sizeof(*rels); i++) ioctl(fd, UI_SET_RELBIT, rels[i]);
    struct input_id id = {BUS_VIRTUAL, 0x2020, 0x7430, 1};
    return finish_dev(fd, MOUSE_NAME, id);
}

// Restrict the session device to ordinary desktop keys. Power and system buttons stay physical.
static int desktop_key(int key) {
    return (key >= KEY_ESC && key <= KEY_F10) || key == KEY_F11 || key == KEY_F12 ||
        key == KEY_RIGHTCTRL || key == KEY_RIGHTALT || (key >= KEY_HOME && key <= KEY_DELETE) ||
        key == KEY_LEFTMETA || key == KEY_RIGHTMETA;
}

static int desktop_keyboard(void) {
    int fd = open("/dev/uinput", O_WRONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    if (ioctl(fd, UI_SET_PHYS, "thorutil/trackpad-kbd") < 0 || ioctl(fd, UI_SET_EVBIT, EV_KEY) < 0) goto fail;
    for (int key = 1; key <= KEY_RIGHTMETA; key++) {
        if (desktop_key(key) && ioctl(fd, UI_SET_KEYBIT, key) < 0) goto fail;
    }
    return finish_dev(fd, "ThorUtil Trackpad Keyboard", (struct input_id){BUS_VIRTUAL, 0x2020, 0x7433, 1});
fail:
    close(fd);
    return -1;
}

static int trackpad_stream(int hid, int flat) {
    int keyboard = hid ? desktop_keyboard() : -1;
    if (hid && keyboard < 0) return 1;
    int keys[KEY_RIGHTMETA + 1] = {0};
    int fd = flat ? -1 : make_mouse();
    if (!flat && fd < 0) {
        perror("trackpad mouse");
        return 1;
    }
    // Allow Android to register the input device before accepting the first gesture.
    usleep(150000);
    puts("ready");
    fflush(stdout);
    static const struct { const char *down, *up, *click; int code; } holds[] = {
        {"left-down\n", "left-up\n", "click\n", BTN_LEFT},
        {"right-down\n", "right-up\n", "right\n", BTN_RIGHT},
        {"middle-down\n", "middle-up\n", "middle\n", BTN_MIDDLE},
        {"back-down\n", "back-up\n", NULL, BTN_SIDE},
        {"forward-down\n", "forward-up\n", NULL, BTN_EXTRA},
    };
    int held[sizeof(holds) / sizeof(*holds)] = {0};
    char line[64];
    while (fgets(line, sizeof(line), stdin)) {
        int key, value;
        char tail;
        if (hid && sscanf(line, "key %3d %1d %c", &key, &value, &tail) == 2 && desktop_key(key) &&
            (value == 0 || value == 1)) {
            if (keys[key] != value) {
                keys[key] = value;
                emit(keyboard, EV_KEY, key, value);
                emit(keyboard, EV_SYN, SYN_REPORT, 0);
            }
            continue;
        }
        if (flat) continue;
        size_t i;
        for (i = 0; i < sizeof(holds) / sizeof(*holds); i++) {
            int down = !strcmp(line, holds[i].down);
            if (holds[i].click && !strcmp(line, holds[i].click)) {
                if (!held[i]) {
                    emit(fd, EV_KEY, holds[i].code, 1);
                    emit(fd, EV_SYN, SYN_REPORT, 0);
                    emit(fd, EV_KEY, holds[i].code, 0);
                    emit(fd, EV_SYN, SYN_REPORT, 0);
                }
                break;
            }
            if (!down && strcmp(line, holds[i].up)) continue;
            if (held[i] != down) {
                held[i] = down;
                emit(fd, EV_KEY, holds[i].code, down);
                emit(fd, EV_SYN, SYN_REPORT, 0);
            }
            break;
        }
        if (i < sizeof(holds) / sizeof(*holds)) continue;
        int dx, dy;
        char extra;
        if (sscanf(line, "move %5d %5d %c", &dx, &dy, &extra) == 2 &&
                   dx >= -2048 && dx <= 2048 && dy >= -2048 && dy <= 2048) {
            if (dx) emit(fd, EV_REL, REL_X, dx);
            if (dy) emit(fd, EV_REL, REL_Y, dy);
            if (dx || dy) emit(fd, EV_SYN, SYN_REPORT, 0);
        } else if (sscanf(line, "scroll %5d %5d %c", &dx, &dy, &extra) == 2 &&
                   dx >= -32 && dx <= 32 && dy >= -32 && dy <= 32) {
            if (dx) emit(fd, EV_REL, REL_HWHEEL, dx);
            if (dy) emit(fd, EV_REL, REL_WHEEL, dy);
            if (dx || dy) emit(fd, EV_SYN, SYN_REPORT, 0);
        }
    }
    for (size_t i = 0; i < sizeof(holds) / sizeof(*holds); i++) {
        if (held[i]) emit(fd, EV_KEY, holds[i].code, 0);
    }
    if (fd >= 0) {
        emit(fd, EV_SYN, SYN_REPORT, 0);
        ioctl(fd, UI_DEV_DESTROY);
        close(fd);
    }
    if (hid) {
        for (int key = 1; key <= KEY_RIGHTMETA; key++) if (keys[key]) emit(keyboard, EV_KEY, key, 0);
        emit(keyboard, EV_SYN, SYN_REPORT, 0);
        ioctl(keyboard, UI_DEV_DESTROY);
        close(keyboard);
    }
    return 0;
}

// Clone of the pad's capabilities so Android keeps the same keylayout for passthrough.
static int make_pass(int pad) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) return -1;
    unsigned long kb[NBITS(KEY_CNT)] = {0}, ab[NBITS(ABS_CNT)] = {0};
    ioctl(pad, EVIOCGBIT(EV_KEY, sizeof(kb)), kb);
    ioctl(pad, EVIOCGBIT(EV_ABS, sizeof(ab)), ab);
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    for (int k = 0; k < KEY_CNT; k++)
        if (TEST_BIT(k, kb)) ioctl(fd, UI_SET_KEYBIT, k);
    ioctl(fd, UI_SET_EVBIT, EV_ABS);
    for (int a = 0; a < ABS_CNT; a++) {
        if (!TEST_BIT(a, ab)) continue;
        struct uinput_abs_setup as;
        memset(&as, 0, sizeof(as));
        as.code = a;
        ioctl(pad, EVIOCGABS(a), &as.absinfo);
        as.absinfo.value = 0;
        ioctl(fd, UI_SET_ABSBIT, a);
        ioctl(fd, UI_ABS_SETUP, &as);
    }
    struct input_id id;
    ioctl(pad, EVIOCGID, &id);
    return finish_dev(fd, PASS_NAME, id);
}

// Persistent uinput device for fast lone AYN re-emit without 400ms uinput creation latency.
static int make_trackpad_keyboard(void) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) return -1;
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    static const int keys[] = {KEY_UP, KEY_RIGHT, KEY_DOWN, KEY_LEFT, KEY_TAB};
    for (size_t i = 0; i < sizeof(keys) / sizeof(*keys); i++) ioctl(fd, UI_SET_KEYBIT, keys[i]);
    struct input_id id = {BUS_VIRTUAL, 0x2020, 0x7432, 1};
    return finish_dev(fd, "ThorUtil Shared Trackpad Keys", id);
}

static int make_ayn_uinput(void) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) return -1;
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    ioctl(fd, UI_SET_KEYBIT, AYN_SCAN);
    struct input_id id = {BUS_VIRTUAL, AYN_VENDOR, AYN_PRODUCT, 1};
    return finish_dev(fd, AYN_NAME, id);
}

// Fallback CLI path when the daemon is not running; uinput devices take ~100 ms to register.
static int ayn_tap(void) {
    int fd = open("/dev/uinput", O_WRONLY | O_CLOEXEC);
    if (fd < 0) { perror("uinput"); return 1; }
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    ioctl(fd, UI_SET_KEYBIT, AYN_SCAN);
    struct input_id id = {BUS_VIRTUAL, AYN_VENDOR, AYN_PRODUCT, 1};
    if ((fd = finish_dev(fd, AYN_NAME, id)) < 0) return 1;
    usleep(150000);
    emit(fd, EV_KEY, AYN_SCAN, 1);
    emit(fd, EV_SYN, SYN_REPORT, 0);
    usleep(50000);
    emit(fd, EV_KEY, AYN_SCAN, 0);
    emit(fd, EV_SYN, SYN_REPORT, 0);
    usleep(200000);
    ioctl(fd, UI_DEV_DESTROY);
    close(fd);
    return 0;
}

static void destroy(int *fd) {
    if (*fd < 0) return;
    ioctl(*fd, UI_DEV_DESTROY);
    close(*fd);
    *fd = -1;
}

enum mouse_action {
#define MOUSE_BINDING(linux_key, android_key, action, button, face) MOUSE_##action,
#include "mouse-bindings.def"
#undef MOUSE_BINDING
};

static int mouse_binding(int code) {
    switch (code) {
#define MOUSE_BINDING(linux_key, android_key, action, button, face) \
    case linux_key: return pass_face_buttons && face ? -1 : MOUSE_##action;
#include "mouse-bindings.def"
#undef MOUSE_BINDING
    default: return -1;
    }
}

static const int mouse_btns[] = {
#define MOUSE_BINDING(linux_key, android_key, action, button, face) [MOUSE_##action] = button,
#include "mouse-bindings.def"
#undef MOUSE_BINDING
};
// Clockwise order so adding (5 - rot) % 4 rotates D-pad keys to match display orientation.
static const int dpad_btns[4] = {BTN_DPAD_UP, BTN_DPAD_RIGHT, BTN_DPAD_DOWN, BTN_DPAD_LEFT};

static int dpad_index(int code) {
    for (int i = 0; i < 4; i++)
        if (dpad_btns[i] == code) return i;
    return -1;
}

static int arrow_key(int index) {
    static const int keys[] = {KEY_UP, KEY_RIGHT, KEY_DOWN, KEY_LEFT};
    return keys[index];
}

static int arrow_changed(struct bridge *b, int index, unsigned int source, int pressed) {
    unsigned int before = b->arrow_sources[index];
    if (pressed) b->arrow_sources[index] |= source;
    else b->arrow_sources[index] &= ~source;
    unsigned int after = b->arrow_sources[index];
    return (before == 0) != (after == 0);
}

static void route_arrow(struct bridge *b, int index, unsigned int source, int pressed) {
    if (arrow_changed(b, index, source, pressed) && b->keyboard >= 0) {
        emit(b->keyboard, EV_KEY, arrow_key(index), pressed);
        emit(b->keyboard, EV_SYN, SYN_REPORT, 0);
    }
}

static void sync_hat(struct bridge *b, int send_syn) {
    int rx = b->ax[ABS_HAT0X], ry = b->ax[ABS_HAT0Y];
    int d = (5 - b->rotation[b->bottom]) % 4;
    for (int i = 0; i < d; i++) { int t = rx; rx = -ry; ry = t; }
    int changed = 0;
    if (rx != b->hat_out[0]) {
        b->hat_out[0] = rx;
        emit(b->pass, EV_ABS, ABS_HAT0X, rx);
        changed = 1;
    }
    if (ry != b->hat_out[1]) {
        b->hat_out[1] = ry;
        emit(b->pass, EV_ABS, ABS_HAT0Y, ry);
        changed = 1;
    }
    if (changed && send_syn) emit(b->pass, EV_SYN, SYN_REPORT, 0);
}

// Android puts the mouse pointer on display 0 unless desktop mode on external
// displays is on; the choice is only re-read when viewports change, so nudge
// the bottom panel size by 1 px and restore it (keeps any user size override).
static const char *move_script =
    "k=force_desktop_mode_on_external_displays;"
    "[ \"$2\" = lazy ] && [ \"$(settings get global $k)\" != 1 ] && exit 0;"
    // Desktop mode pins the bottom display's rotation; unpin before it applies so
    // a held portrait doesn't flip to landscape and back. "default" restores it.
    "[ $1 = 1 ] && wm fixed-to-user-rotation -d 4 disabled;"
    "settings put global $k $1 || exit 1;"
    "o=$(wm size -d 4); s=$(echo \"$o\" | sed -n 's/Override size: //p');"
    "[ -n \"$s\" ] || s=$(echo \"$o\" | sed -n 's/Physical size: //p');"
    "wm size ${s%x*}x$((${s#*x} - 1)) -d 4;"
    "case \"$o\" in *Override*) wm size $s -d 4;; *) wm size reset -d 4;; esac;"
    "[ $1 = 1 ] || wm fixed-to-user-rotation -d 4 default";

static pid_t run_move(int bottom, int lazy) {
    pid_t pid = fork();
    if (pid == 0) {
        execl("/system/bin/sh", "sh", "-c", move_script, "sh", bottom ? "1" : "0", lazy ? "lazy" : "", (char *)NULL);
        _exit(127);
    }
    return pid;
}

static void reap(struct bridge *b) {
    if (b->mover > 0 && waitpid(b->mover, NULL, WNOHANG) == b->mover) b->mover = 0;
    pid_t p;
    while ((p = waitpid(-1, NULL, WNOHANG)) > 0)
        if (p == b->mover) b->mover = 0;
}

static int trackpad_shared_active(void) {
    int fd = open(trackpad_lock_path, O_RDWR | O_CLOEXEC);
    if (fd < 0) return 0;
    if (flock(fd, LOCK_EX | LOCK_NB) == 0) {
        close(fd);
        return 0;
    }
    int active = errno == EWOULDBLOCK;
    close(fd);
    return active;
}

static int shared_lock(const char *path, int flags) {
    int fd = open(path, O_RDONLY | O_CREAT | flags, 0666);
    if (fd >= 0 && flock(fd, LOCK_SH | LOCK_NB) != 0) {
        int error = errno;
        close(fd);
        errno = error;
        return -1;
    }
    return fd;
}

static void move_pointer(struct bridge *b, int bottom, int wait, int lazy) {
    reap(b);
    if (b->mover > 0) {
        if (!wait) return;
        waitpid(b->mover, NULL, 0);
        b->mover = 0;
    }
    // The move worker holds this lock until the bottom display has been reconfigured.
    int guard = bottom ? shared_lock(trackpad_lock_path, 0) : -1;
    if (bottom && guard < 0) return;
    pid_t pid = run_move(bottom, lazy);
    if (guard >= 0) close(guard);
    if (pid < 0) { perror("fork"); return; }
    b->bottom = bottom;
    if (rotate_dpad && b->active) sync_hat(b, 1);
    if (wait) waitpid(pid, NULL, 0);
    else b->mover = pid;
    fprintf(stderr, "pointer on %s\n", bottom ? "bottom" : "top");
}

static int consumed_abs(int code) {
    return code == ABS_X || code == ABS_Y || code == ABS_Z || code == ABS_RZ;
}

static void reset_sticks(struct bridge *b) {
    b->left = b->right = (struct stick_state){0};
    b->acc_x = b->acc_y = b->acc_w = b->acc_h = 0;
}

static void report_sticks(struct bridge *b);

static void set_active(struct bridge *b, int on) {
    if (on == b->active) return;
    if (on) {
        b->pointer_lock = shared_lock(pointer_lock_path, O_CLOEXEC);
        if (b->pointer_lock < 0) return;
        b->mouse = make_mouse();
        b->pass = make_pass(b->pad);
        if (b->mouse < 0 || b->pass < 0 || ioctl(b->pad, EVIOCGRAB, 1) < 0) {
            perror("activate");
            destroy(&b->mouse);
            destroy(&b->pass);
            close(b->pointer_lock);
            b->pointer_lock = -1;
            return;
        }
        reset_sticks(b);
        report_sticks(b);
        b->last_mouse_ms = now_ms();
        b->cursor_hidden = 0;
        b->hidden_at_ms = 0;
        memset(b->dpad_out, 0, sizeof(b->dpad_out));
        memset(b->hat_out, 0, sizeof(b->hat_out));
        if (b->focus && !b->bottom) move_pointer(b, 1, 0, 0);
    } else {
        if (b->cursor_hidden) {
            b->cursor_hidden = 0;
            b->hidden_at_ms = 0;
            set_pointer_icon(POINTER_ICON_DEFAULT);
        }
        for (int i = 0; i < 5; i++)
            if (b->held[i]) emit(b->mouse, EV_KEY, mouse_btns[i], 0);
        if (b->mouse >= 0) emit(b->mouse, EV_SYN, SYN_REPORT, 0);
        for (int i = 0; i < 4; i++) {
            if (b->dpad_out[i]) emit(b->pass, EV_KEY, b->dpad_out[i], 0);
            if (b->arrow_sources[i]) emit(b->keyboard, EV_KEY, arrow_key(i), 0);
        }
        if (b->shared_select) emit(b->keyboard, EV_KEY, KEY_TAB, 0);
        if (b->keyboard >= 0) emit(b->keyboard, EV_SYN, SYN_REPORT, 0);
        if (b->hat_out[0]) emit(b->pass, EV_ABS, ABS_HAT0X, 0);
        if (b->hat_out[1]) emit(b->pass, EV_ABS, ABS_HAT0Y, 0);
        if (b->pass >= 0) emit(b->pass, EV_SYN, SYN_REPORT, 0);
        memset(b->held, 0, sizeof(b->held));
        memset(b->dpad_out, 0, sizeof(b->dpad_out));
        memset(b->arrow_sources, 0, sizeof(b->arrow_sources));
        memset(b->arrow_hat, 0, sizeof(b->arrow_hat));
        b->shared_select = 0;
        memset(b->hat_out, 0, sizeof(b->hat_out));
        memset(b->routed, 0, sizeof(b->routed));
        ioctl(b->pad, EVIOCGRAB, 0);
        if (b->bottom) move_pointer(b, 0, 1, 0);
        destroy(&b->mouse);
        destroy(&b->pass);
        close(b->pointer_lock);
        b->pointer_lock = -1;
    }
    b->active = on;
    write_state(b);
    if (!b->suspended) notify(!on ? "mouse_off" : b->bottom ? "mouse_on_bottom" : "mouse_on");
    fprintf(stderr, "mouse mode %s\n", on ? "on" : "off");
}

// libinput 1.33.0 filter-trackpoint.c, normalized as in Kanata's stick profile.
static double trackpoint_gain(double v) {
    return 10.06254 - 9.76254 / (1.0 + pow(v / 0.9205459, 1.15363));
}

static double stick_speed(double radius) {
    if (radius <= deadzone) return 0;
    // The CLI accepts a 90% deadzone. Leave travel above it in that case.
    double cap = deadzone >= 0.90 ? 1.0 : 0.90;
    if (radius >= cap) return 1;
    double v = pow((radius - deadzone) / (cap - deadzone), 1.7);
    return v * trackpoint_gain(v) / trackpoint_gain(1.0);
}

static void report_stick(struct stick_state *s, int rx, int ry, double *carry_x, double *carry_y) {
    double x = rx / AXIS_MAX, y = ry / AXIS_MAX;
    if (x == s->x && y == s->y) return;
    double radius = sqrt(x * x + y * y);
    int reversed = s->x * x + s->y * y <= 0;
    if (radius <= HOLD_RADIUS || reversed) s->held_ms = 0;
    if (radius <= deadzone || reversed) *carry_x = *carry_y = 0;
    s->x = x;
    s->y = y;
    s->radius = radius;
    s->speed = stick_speed(radius);
}

// A single read can contain several reversals. Compare complete vectors at each SYN_REPORT.
static void report_sticks(struct bridge *b) {
    report_stick(&b->left, b->ax[ABS_X], b->ax[ABS_Y], &b->acc_x, &b->acc_y);
    report_stick(&b->right, b->ax[ABS_Z], b->ax[ABS_RZ], &b->acc_h, &b->acc_w);
}

static double smoothstep(double t) {
    return t * t * (3.0 - 2.0 * t);
}

static double hold_scale(double radius, long held_ms) {
    if (radius <= HOLD_RADIUS || held_ms >= HOLD_FULL_MS) return 1;
    double tilt = fmin(1.0, (radius - HOLD_RADIUS) * 4.0);
    double time = fmax(0, held_ms - HOLD_DELAY_MS) / (HOLD_FULL_MS - HOLD_DELAY_MS);
    return 1.0 - 0.2 * smoothstep(tilt) * (1.0 - smoothstep(time));
}

static void stick(struct stick_state *s, long dt_ms, int rot, double *ox, double *oy) {
    if (s->radius > HOLD_RADIUS && s->held_ms < HOLD_FULL_MS) {
        s->held_ms += dt_ms;
        if (s->held_ms > HOLD_FULL_MS) s->held_ms = HOLD_FULL_MS;
    }
    if (!s->speed) { *ox = *oy = 0; return; }
    double speed = s->speed * hold_scale(s->radius, s->held_ms);
    double x = s->x / s->radius * speed, y = s->y / s->radius * speed;
    // Stick axes follow the device; pointer axes follow the display. Turn by the
    // difference from the normal grip (rot 1), 90 deg per step.
    int d = (5 - rot) % 4;
    for (int i = 0; i < d; i++) { double t = x; x = -y; y = t; }
    *ox = x; *oy = y;
}

static int sticks_active(const struct bridge *b) {
    return (pointer_speed > 0 && b->left.speed > 0) || (scroll_speed > 0 && b->right.speed > 0);
}

// A custom deadzone above 25% can mute output while Kanata's hold clock still runs.
static int sticks_need_tick(const struct bridge *b) {
    return sticks_active(b) ||
           (pointer_speed > 0 && b->left.radius > HOLD_RADIUS && b->left.held_ms < HOLD_FULL_MS) ||
           (scroll_speed > 0 && b->right.radius > HOLD_RADIUS && b->right.held_ms < HOLD_FULL_MS);
}

static int take(double *acc, double unit) {
    int v = (int)(*acc / unit);
    *acc -= v * unit;
    return v;
}

struct stick_motion { int dx, dy, wheel, horizontal; };

static struct stick_motion stick_motion(struct bridge *b, long dt_ms) {
    double px, py, sx, sy;
    int rot = b->rotation[b->bottom];
    if (b->carry_rotation != rot) {
        b->acc_x = b->acc_y = b->acc_w = b->acc_h = 0;
        b->carry_rotation = rot;
    }
    stick(&b->left, dt_ms, rot, &px, &py);
    stick(&b->right, dt_ms, rot, &sx, &sy);
    double pointer_limit = pointer_speed * POINTER_LIMIT_SCALE;
    b->acc_x += px * pointer_limit * dt_ms / 1000.0;
    b->acc_y += py * pointer_limit * dt_ms / 1000.0;
    // Accumulate milli-notches so 125 ticks of 8 ms at full tilt emit 240, not 239.
    b->acc_w += -sy * scroll_speed * dt_ms;
    b->acc_h += sx * scroll_speed * dt_ms;
    return (struct stick_motion){
        take(&b->acc_x, 1), take(&b->acc_y, 1), take(&b->acc_w, 1000), take(&b->acc_h, 1000)
    };
}

static long stick_dt_ms(long *last, long now) {
    long elapsed = *last && now - *last <= 100 ? now - *last : TICK_MS;
    *last = now;
    return elapsed;
}

static struct stick_motion trackpad_motion(struct bridge *b, long *last, long now) {
    long dt_ms = sticks_need_tick(b) ? stick_dt_ms(last, now) : 0;
    struct stick_motion m = stick_motion(b, dt_ms);
    // A muted hold can finish on this tick. Don't integrate the ensuing idle wait.
    if (!sticks_need_tick(b)) *last = 0;
    return m;
}

static void tick(struct bridge *b, long *last, long now) {
    struct stick_motion m = trackpad_motion(b, last, now);
    if (sticks_active(b)) mouse_activity(b);
    if (!m.dx && !m.dy && !m.wheel && !m.horizontal) return;
    if (m.dx) emit(b->mouse, EV_REL, REL_X, m.dx);
    if (m.dy) emit(b->mouse, EV_REL, REL_Y, m.dy);
    if (m.wheel) emit(b->mouse, EV_REL, REL_WHEEL, m.wheel);
    if (m.horizontal) emit(b->mouse, EV_REL, REL_HWHEEL, m.horizontal);
    emit(b->mouse, EV_SYN, SYN_REPORT, 0);
}

// The Thor reports the D-pad as joystick axes. Android's accessibility filter
// needs the corresponding gamepad buttons to route them to the HID keyboard.
static int trackpad_dpad(struct bridge *b, int type, int code, int value) {
    if (!dpad_arrows) return 0;
    if (type == EV_KEY) {
        int index = dpad_index(code);
        if (index < 0) return 0;
        if (arrow_changed(b, index, 1u, value != 0)) emit(b->pass, EV_KEY, code, value != 0);
        return 1;
    }
    if (type != EV_ABS || (code != ABS_HAT0X && code != ABS_HAT0Y)) return 0;
    int axis = code - ABS_HAT0X;
    int old = b->arrow_hat[axis];
    if (old == value) return 1;
    int negative = axis ? 0 : 3, positive = axis ? 2 : 1;
    int from = old < 0 ? negative : positive, to = value < 0 ? negative : positive;
    if (old && arrow_changed(b, from, 2u, 0)) emit(b->pass, EV_KEY, dpad_btns[from], 0);
    if (value && arrow_changed(b, to, 2u, 1)) emit(b->pass, EV_KEY, dpad_btns[to], 1);
    b->arrow_hat[axis] = value;
    return 1;
}

static void trackpad_event(struct bridge *b, int sticks, int type, int code, int value) {
    if (sticks && type == EV_SYN && code == SYN_REPORT) report_sticks(b);
    if (sticks && type == EV_ABS && consumed_abs(code)) b->ax[code] = value;
    else if (!trackpad_dpad(b, type, code, value)) emit(b->pass, type, code, value);
}

static void sync_trackpad_pad(struct bridge *b, int sticks) {
    unsigned long keys[NBITS(KEY_CNT)] = {0}, down[NBITS(KEY_CNT)] = {0};
    if (ioctl(b->pad, EVIOCGBIT(EV_KEY, sizeof(keys)), keys) >= 0 &&
        ioctl(b->pad, EVIOCGKEY(sizeof(down)), down) >= 0) {
        for (int key = 0; key < KEY_CNT; key++) {
            if (!TEST_BIT(key, keys)) continue;
            trackpad_event(b, sticks, EV_KEY, key, TEST_BIT(key, down));
        }
    }
    for (int code = 0; code < ABS_CNT; code++) {
        struct input_absinfo axis;
        if (ioctl(b->pad, EVIOCGABS(code), &axis) < 0) continue;
        trackpad_event(b, sticks, EV_ABS, code, axis.value);
    }
    if (sticks) report_sticks(b);
    emit(b->pass, EV_SYN, SYN_REPORT, 0);
}

static int trackpad_controller(int rotation, int sticks) {
    struct bridge b = {.pad = -1, .pass = -1, .rotation = {rotation, rotation}};
    int ready = 0, dropped = 0;
    long last_tick = 0;
    while (1) {
        if (b.pad < 0) {
            b.pad = find_dev(PAD_NAME, 0);
            if (b.pad >= 0) {
                b.pass = make_pass(b.pad);
                if (b.pass < 0 || ioctl(b.pad, EVIOCGRAB, 1) < 0) {
                    destroy(&b.pass);
                    close(b.pad);
                    b.pad = -1;
                } else {
                    sync_trackpad_pad(&b, sticks);
                    dropped = 0;
                }
            }
            if (!ready && b.pad >= 0) {
                puts("ready");
                fflush(stdout);
                int flags = fcntl(STDOUT_FILENO, F_GETFL);
                if (flags >= 0) fcntl(STDOUT_FILENO, F_SETFL, flags | O_NONBLOCK);
                ready = 1;
            }
        }
        struct pollfd fds[] = {{.fd = STDIN_FILENO, .events = POLLIN}, {.fd = b.pad, .events = POLLIN}};
        int timeout = b.pad < 0 ? 250 : sticks_need_tick(&b) ? TICK_MS : -1;
        int result = poll(fds, 2, timeout);
        if (fds[0].revents || (result < 0 && errno != EINTR)) break;
        if (result < 0) continue;
        int lost = fds[1].revents & (POLLERR | POLLHUP | POLLNVAL);
        if (!lost && (fds[1].revents & POLLIN)) {
            struct input_event events[32];
            ssize_t n;
            while ((n = read(b.pad, events, sizeof(events))) > 0) {
                for (ssize_t i = 0; i < n / (ssize_t)sizeof(*events); i++) {
                    struct input_event *ev = &events[i];
                    if (ev->type == EV_SYN && ev->code == SYN_DROPPED) {
                        dropped = 1;
                        reset_sticks(&b);
                        last_tick = 0;
                        memset(b.ax, 0, sizeof(b.ax));
                    } else if (dropped) {
                        if (ev->type == EV_SYN && ev->code == SYN_REPORT) {
                            dropped = 0;
                            sync_trackpad_pad(&b, sticks);
                        }
                    } else trackpad_event(&b, sticks, ev->type, ev->code, ev->value);
                }
            }
            lost = n == 0 || (n < 0 && errno != EAGAIN && errno != EINTR);
        }
        if (lost) {
            close(b.pad);
            b.pad = -1;
            destroy(&b.pass);
            memset(b.arrow_sources, 0, sizeof(b.arrow_sources));
            memset(b.arrow_hat, 0, sizeof(b.arrow_hat));
            memset(b.ax, 0, sizeof(b.ax));
            reset_sticks(&b);
        }
        if (!sticks) continue;
        struct stick_motion m = trackpad_motion(&b, &last_tick, now_ms());
        if (m.dx || m.dy || m.wheel || m.horizontal) {
            char line[64];
            int count = snprintf(line, sizeof(line), "%d %d %d %d\n", m.dx, m.dy, m.horizontal, m.wheel);
            if (write(STDOUT_FILENO, line, count) < 0 && errno != EAGAIN && errno != EINTR) break;
        }
    }
    if (b.pad >= 0) close(b.pad);
    destroy(&b.pass);
    return 0;
}

static void handle(struct bridge *b, const struct input_event *ev) {
    if (ev->type == EV_SYN && ev->code == SYN_DROPPED) {
        b->sticks_dropped = 1;
        reset_sticks(b);
        b->ax[ABS_X] = b->ax[ABS_Y] = b->ax[ABS_Z] = b->ax[ABS_RZ] = 0;
        return;
    }
    if (b->sticks_dropped && ev->type == EV_ABS && consumed_abs(ev->code)) return;
    if (ev->type == EV_ABS && ev->code < ABS_CNT) b->ax[ev->code] = ev->value;
    if (ev->type == EV_SYN && ev->code == SYN_REPORT) {
        if (b->sticks_dropped) {
            for (int code = 0; code < ABS_CNT; code++) {
                struct input_absinfo axis;
                if (consumed_abs(code) && ioctl(b->pad, EVIOCGABS(code), &axis) >= 0) b->ax[code] = axis.value;
            }
            b->sticks_dropped = 0;
        }
        if (b->active) report_sticks(b);
    }
    // Merge BTN_DPAD_* and HAT reports so duplicate physical-source events keep
    // one HID arrow held until both representations report release.
    if (dpad_arrows && b->active && ev->type == EV_ABS &&
        (ev->code == ABS_HAT0X || ev->code == ABS_HAT0Y)) {
        int axis = ev->code == ABS_HAT0X ? 0 : 1;
        int old = b->arrow_hat[axis];
        int next = ev->value;
        int old_index = axis == 0 ? (old < 0 ? 3 : 1) : (old < 0 ? 0 : 2);
        int next_index = axis == 0 ? (next < 0 ? 3 : 1) : (next < 0 ? 0 : 2);
        if (old != next && b->keyboard < 0) b->keyboard = make_trackpad_keyboard();
        if (old != next && b->keyboard >= 0) {
            if (old) route_arrow(b, old_index, 2u << axis, 0);
            if (next) route_arrow(b, next_index, 2u << axis, 1);
        }
        b->arrow_hat[axis] = next;
        return;
    }
    // Outside shared Trackpad, Select still passes through and double-press toggles Mouse Emu.
    int shared_trackpad = trackpad_shared_active();
    int index = ev->type == EV_KEY ? dpad_index(ev->code) : -1;
    if (index >= 0 && ((dpad_arrows && (b->active || shared_trackpad)) || b->arrow_sources[index])) {
        if (b->keyboard < 0) b->keyboard = make_trackpad_keyboard();
        if (b->keyboard >= 0) {
            route_arrow(b, index, 1u, ev->value != 0);
            return;
        }
    }
    if (b->active && ev->type == EV_KEY) {
        if (ev->code == BTN_SELECT && (shared_trackpad || b->shared_select)) {
            if (b->keyboard < 0) b->keyboard = make_trackpad_keyboard();
            if (b->keyboard >= 0) {
                emit(b->keyboard, EV_KEY, KEY_TAB, ev->value);
                emit(b->keyboard, EV_SYN, SYN_REPORT, 0);
                b->shared_select = ev->value != 0;
                if (shared_trackpad) b->sel_at = 0;
                return;
            }
        }
    }
    if (ev->type == EV_KEY && ev->code == BTN_SELECT && ev->value == 1 && !shared_trackpad) {
        long t = now_ms();
        if (b->sel_at && t - b->sel_at <= DOUBLE_MS) { b->want_toggle = 1; b->sel_at = 0; }
        else b->sel_at = t;
    }
    if (!b->active) return;

    // AYN combos belong to the app's key filter, so hand the buttons to Android.
    if (ev->type == EV_KEY && ev->code < KEY_CNT) {
        // Pad Back is a modifier in the app; route L1/R1 while held for Back+L1/R1.
        if (ev->code == KEY_BACK && ev->value != 2) b->back_held = ev->value;
        if (ev->value == 1) {
            b->routed[ev->code] = b->ayn || (b->back_held && (ev->code == BTN_TL || ev->code == BTN_TR));
            if (mouse_binding(ev->code) == MOUSE_SWITCH && !b->routed[ev->code]) {
                int guard = shared_lock(trackpad_lock_path, O_CLOEXEC);
                if (guard >= 0) close(guard);
                else if (errno == EWOULDBLOCK) b->routed[ev->code] = 1;
            }
        }
        if (b->routed[ev->code]) {
            if (ev->value == 0) b->routed[ev->code] = 0;
            emit(b->pass, EV_KEY, ev->code, ev->value);
            return;
        }
    }
    int binding = ev->type == EV_KEY ? mouse_binding(ev->code) : -1;
    if (binding == MOUSE_SWITCH) {
        if (ev->value == 1) {
            mouse_activity(b);
            int previous = b->bottom;
            move_pointer(b, !previous, 0, 0);
            if (b->bottom != previous) notify(b->bottom ? "pointer_bottom" : "pointer_top");
        }
        return;
    }
    if (ev->type == EV_KEY) {
        int i = binding;
        if (i >= 0) {
            if (ev->value == 2) return;
            mouse_activity(b);
            b->held[i] = ev->value != 0;
            emit(b->mouse, EV_KEY, mouse_btns[i], b->held[i]);
            emit(b->mouse, EV_SYN, SYN_REPORT, 0);
            return;
        }
        int di = rotate_dpad ? dpad_index(ev->code) : -1;
        if (di >= 0) {
            int out_code;
            if (ev->value == 1) {
                int d = (5 - b->rotation[b->bottom]) % 4;
                out_code = dpad_btns[(di + d) % 4];
                b->dpad_out[di] = out_code;
            } else {
                out_code = b->dpad_out[di] ? b->dpad_out[di] : ev->code;
                if (ev->value == 0) b->dpad_out[di] = 0;
            }
            emit(b->pass, EV_KEY, out_code, ev->value);
            return;
        }
    }
    if (rotate_dpad && ev->type == EV_ABS && (ev->code == ABS_HAT0X || ev->code == ABS_HAT0Y)) {
        sync_hat(b, 0);
        return;
    }
    if (ev->type == EV_ABS && consumed_abs(ev->code)) return;
    emit(b->pass, ev->type, ev->code, ev->value);
}

// The app writes "top" or "bottom" here, then sends SIGUSR2.
static void sync_cmd(struct bridge *b) {
    char buf[16] = {0};
    FILE *f = fopen(cmd_path, "r");
    if (!f) return;
    if (!fgets(buf, sizeof(buf), f)) buf[0] = 0;
    fclose(f);
    unlink(cmd_path);
    if (!strncmp(buf, "top", 3)) b->focus = 0;
    else if (!strncmp(buf, "bottom", 6)) b->focus = 1;
    else return;
    if (b->active && b->bottom != b->focus) {
        mouse_activity(b);
        move_pointer(b, b->focus, 0, 0);
    }
}

static void sync_tap(struct bridge *b) {
    if (unlink(tap_path) != 0) return;
    if (b->ayn_uinput < 0) b->ayn_uinput = make_ayn_uinput();
    if (b->ayn_uinput < 0) return;
    emit(b->ayn_uinput, EV_KEY, AYN_SCAN, 1);
    emit(b->ayn_uinput, EV_SYN, SYN_REPORT, 0);
    usleep(20000);
    emit(b->ayn_uinput, EV_KEY, AYN_SCAN, 0);
    emit(b->ayn_uinput, EV_SYN, SYN_REPORT, 0);
}

static void sync_rotation(struct bridge *b) {
    char buf[16] = {0};
    FILE *f = fopen(rotation_path, "r");
    if (!f) return;
    if (!fgets(buf, sizeof(buf), f)) buf[0] = 0;
    fclose(f);
    // "<top> <bottom>" Surface.ROTATION_* values.
    int t, m;
    if (sscanf(buf, "%d %d", &t, &m) != 2 || t < 0 || t > 3 || m < 0 || m > 3) return;
    b->rotation[0] = t;
    b->rotation[1] = m;
    if (rotate_dpad && b->active) sync_hat(b, 1);
}

// Passive (no grab). Touching a screen moves the pointer there only in mouse mode.
static void read_touch(struct bridge *b, int i) {
    struct input_event ev[32];
    ssize_t n;
    int down = 0;
    while ((n = read(b->touch_fd[i], ev, sizeof(ev))) > 0)
        for (ssize_t k = 0; k < n / (ssize_t)sizeof(*ev); k++)
            if (ev[k].type == EV_KEY && ev[k].code == BTN_TOUCH && ev[k].value == 1) down = 1;
    if (n < 0 && errno != EAGAIN) { close(b->touch_fd[i]); b->touch_fd[i] = -1; return; }
    if (!down) return;
    // "<display> <CLOCK_MONOTONIC ms>", compared against SystemClock.uptimeMillis().
    long t = now_ms();
    if (i != b->last_touch_disp || t - b->last_touch_ms >= 250) {
        char buf[32];
        int len = snprintf(buf, sizeof buf, "%d %ld\n", i ? 4 : 0, t);
        write_atomic(touch_path, buf, len);
        b->last_touch_disp = i;
        b->last_touch_ms = t;
    }
    if (!ignore_touch_focus) {
        b->focus = i;
        if (b->active && b->bottom != i) move_pointer(b, i, 0, 0);
    }
}

static void read_ayn(struct bridge *b) {
    struct input_event ev[16];
    ssize_t n;
    while ((n = read(b->ayn_fd, ev, sizeof(ev))) > 0)
        for (ssize_t i = 0; i < n / (ssize_t)sizeof(*ev); i++)
            if (ev[i].type == EV_KEY && ev[i].code == AYN_SCAN && ev[i].value != 2) b->ayn = ev[i].value;
    if (n < 0 && errno != EAGAIN) { close(b->ayn_fd); b->ayn_fd = -1; b->ayn = 0; }
}

// Keyguard: release the pad so it can enter a PIN; the app signals SIGUSR2 after
// creating or removing the suspend file, so repeated signals are harmless.
static void sync_suspend(struct bridge *b) {
    int want = access(suspend_path, F_OK) == 0;
    if (want == b->suspended) return;
    // Mark suspended first so the lockscreen switch stays silent.
    b->suspended = 1;
    if (want) {
        b->resume_active = b->active;
        set_active(b, 0);
    } else if (b->resume_active) {
        set_active(b, 1);
    }
    b->suspended = want;
    write_state(b);
    fprintf(stderr, "%s\n", want ? "suspended" : "resumed");
}

// screen_focus_lock: 0 auto, 1 top, 2 bottom. Auto counts as top.
static int read_focus_lock(void) {
    FILE *p = popen("settings get system screen_focus_lock 2>/dev/null", "r");
    char buf[16] = {0};
    if (!p) return 0;
    if (!fgets(buf, sizeof(buf), p)) buf[0] = 0;
    pclose(p);
    return atoi(buf) == 2;
}

static void usage(const char *argv0) {
    fprintf(stderr,
            "usage: %s [-a] [-b] [-r] [-t] [-i idle_s] [-d deadzone 0-0.9] [-p pointer reference px/s] [-s scroll limit 0-240 notches/s] [-f state file]\n"
            "       %s -k | -P | -K | -H | -T | -G | -D | -J rotation [-d deadzone] [-p pointer] [-s scroll]\n"
            "  -a  start in mouse mode\n"
            "  -b  pass A/B/X/Y to apps in mouse mode\n"
            "  -r  rotate D-pad to match display orientation in mouse mode\n"
            "  -q  send D-pad arrows in mouse mode or normalize HAT to D-pad buttons with -J\n"
            "  -t  ignore touch focus and start mouse mode on top screen\n"
            "  -i  hide cursor after N idle seconds in mouse mode (0 = off)\n"
            "  -k  send one AYN key tap and exit\n"
            "  -P  read trackpad movement and clicks from stdin without grabbing the pad\n"
            "  -K  read desktop keyboard and trackpad commands until stdin closes\n"
            "  -H  read desktop keyboard commands for the flat cursor until stdin closes\n"
            "  -T  block the physical top touchscreen until stdin closes\n"
            "  -G  route physical top touch contacts to Trackpad until stdin closes\n"
            "  -D  normalize D-pad axes to buttons and pass both sticks through\n"
            "  -J  send controller stick movement to Trackpad and forward other controller input\n"
            "  L3 in mouse mode moves the pointer between top and bottom screens\n"
            "  SIGUSR1 toggles mouse mode; double-press Select also toggles\n"
            "  SIGUSR2 re-reads the suspend file (exists = suspended), the cmd file (top|bottom focus), and the rotation file\n",
            argv0, argv0);
}

int main(int argc, char **argv) {
    int start_active = 0, stick_rotation = -1, opt;
    while ((opt = getopt(argc, argv, "abrqti:d:p:s:f:hkPKHTGDJ:")) != -1) {
        switch (opt) {
        case 'k': return ayn_tap();
        case 'P': return trackpad_stream(0, 0);
        case 'K': return trackpad_stream(1, 0);
        case 'H': return trackpad_stream(1, 1);
        case 'T': return block_top_touch(0);
        case 'G': return block_top_touch(1);
        case 'D':
            dpad_arrows = 1;
            return trackpad_controller(0, 0);
        case 'J':
            if (strlen(optarg) != 1 || *optarg < '0' || *optarg > '3') { usage(argv[0]); return 2; }
            stick_rotation = *optarg - '0';
            break;
        case 'a': start_active = 1; break;
        case 'b': pass_face_buttons = 1; break;
        case 'r': rotate_dpad = 1; break;
        case 'q': dpad_arrows = 1; break;
        case 't': ignore_touch_focus = 1; break;
        case 'i': idle_hide_ms = atoi(optarg) * 1000; break;
        case 'd': deadzone = atof(optarg); break;
        case 'p': pointer_speed = atof(optarg); break;
        case 's': scroll_speed = atof(optarg); break;
        case 'f': state_path = optarg; break;
        default: usage(argv[0]); return opt == 'h' ? 0 : 2;
        }
    }
    if (!isfinite(deadzone) || deadzone < 0 || deadzone > 0.9 || idle_hide_ms < 0 ||
        !isfinite(pointer_speed) || pointer_speed < 0 || pointer_speed > 4000 ||
        !isfinite(scroll_speed) || scroll_speed < 0 || scroll_speed > SCROLL_MAX) {
        usage(argv[0]);
        return 2;
    }
    if (stick_rotation >= 0) return trackpad_controller(stick_rotation, 1);

    umask(0);
    // Single instance: boot start and the app can both try to launch this.
    int lock = open(lock_path, O_RDONLY | O_CREAT | O_CLOEXEC, 0666);
    if (lock < 0 || flock(lock, LOCK_EX | LOCK_NB) < 0) {
        fprintf(stderr, "already running\n");
        return 1;
    }
    chmod(lock_path, 0666);

    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = on_term;
    sigaction(SIGTERM, &sa, NULL);
    sigaction(SIGINT, &sa, NULL);
    sigaction(SIGHUP, &sa, NULL);
    sa.sa_handler = on_usr1;
    sigaction(SIGUSR1, &sa, NULL);
    sa.sa_handler = on_usr2;
    sigaction(SIGUSR2, &sa, NULL);

    struct bridge b;
    memset(&b, 0, sizeof(b));
    b.pad = b.mouse = b.pass = b.ayn_fd = b.ayn_uinput = b.keyboard = b.pointer_lock = -1;
    b.touch_fd[0] = b.touch_fd[1] = -1;
    b.last_touch_disp = -1;
    b.ayn_uinput = make_ayn_uinput();
    b.keyboard = make_trackpad_keyboard();
    write_state(&b);
    // A killed daemon can leave the pointer on the bottom screen.
    move_pointer(&b, 0, 1, 1);
    b.focus = ignore_touch_focus ? 0 : read_focus_lock();
    b.rotation[0] = b.rotation[1] = 1;
    sync_rotation(&b);
    sync_suspend(&b);

    long last_tick = 0;
    while (!quit_flag) {
        if (b.pad < 0) {
            b.pad = find_dev(PAD_NAME, 0);
            if (b.pad < 0) { sleep(2); continue; }
            fprintf(stderr, "pad attached\n");
            b.sticks_dropped = 0;
            memset(b.ax, 0, sizeof(b.ax));
            if (start_active && !b.suspended) set_active(&b, 1);
            else if (start_active) {
                b.resume_active = 1;
                write_state(&b);
            }
        }

        if (b.ayn_fd < 0) b.ayn_fd = find_dev(AYN_NAME, 0x0001);
        for (int i = 0; i < 2; i++)
            if (b.touch_fd[i] < 0) b.touch_fd[i] = find_dev(touch_names[i], 0);

        int moving = b.active && sticks_need_tick(&b);
        int timeout = -1;
        if (moving) {
            timeout = TICK_MS;
        } else if (b.active && idle_hide_ms > 0 && !mouse_btns_held(&b)) {
            long t = now_ms();
            long rem = -1;
            if (b.cursor_hidden == 0) rem = (b.last_mouse_ms + idle_hide_ms) - t;
            else if (b.cursor_hidden == 1) rem = (b.hidden_at_ms + IDLE_REHIDE_MS) - t;
            if (b.cursor_hidden < 2) {
                if (rem < 0) rem = 0;
                else if (rem > 60000) rem = 60000;
                timeout = (int)rem;
            }
        }
        struct pollfd fds[4] = {{.fd = b.pad, .events = POLLIN}, {.fd = b.ayn_fd, .events = POLLIN},
                                {.fd = b.touch_fd[0], .events = POLLIN}, {.fd = b.touch_fd[1], .events = POLLIN}};
        struct pollfd pfd;
        int r = poll(fds, 4, timeout);
        pfd = fds[0];
        if (fds[1].revents) read_ayn(&b);
        for (int i = 0; i < 2; i++)
            if (fds[2 + i].revents) read_touch(&b, i);

        if (suspend_flag) { suspend_flag = 0; sync_suspend(&b); sync_cmd(&b); sync_tap(&b); sync_rotation(&b); }
        if (toggle_flag) { toggle_flag = 0; if (!b.suspended) set_active(&b, !b.active); }

        if (r > 0 && (pfd.revents & (POLLERR | POLLHUP | POLLNVAL))) goto lost;
        if (r > 0) {
            struct input_event ev[64];
            ssize_t n;
            while ((n = read(b.pad, ev, sizeof(ev))) > 0)
                for (ssize_t i = 0; i < n / (ssize_t)sizeof(*ev); i++) handle(&b, &ev[i]);
            if (n < 0 && errno != EAGAIN) goto lost;
        }

        reap(&b);
        if (b.want_toggle) { b.want_toggle = 0; if (!b.suspended) set_active(&b, !b.active); }

        if (b.active && sticks_need_tick(&b)) {
            tick(&b, &last_tick, now_ms());
        } else {
            last_tick = 0;
            if (b.active) {
                b.acc_x = b.acc_y = b.acc_w = b.acc_h = 0;
                if (idle_hide_ms > 0 && !mouse_btns_held(&b)) {
                    long t = now_ms();
                    if (b.cursor_hidden == 0 && t - b.last_mouse_ms >= idle_hide_ms) {
                        b.cursor_hidden = 1;
                        b.hidden_at_ms = t;
                        set_pointer_icon(POINTER_ICON_NULL);
                    } else if (b.cursor_hidden == 1 && t - b.hidden_at_ms >= IDLE_REHIDE_MS) {
                        b.cursor_hidden = 2;
                        set_pointer_icon(POINTER_ICON_NULL);
                    }
                }
            }
        }
        continue;
    lost:
        fprintf(stderr, "pad lost, rescanning\n");
        start_active = b.active;
        set_active(&b, 0);
        close(b.pad);
        b.pad = -1;
        last_tick = 0;
    }

    set_active(&b, 0);
    destroy(&b.ayn_uinput);
    destroy(&b.keyboard);
    if (b.pad >= 0) close(b.pad);
    if (b.ayn_fd >= 0) close(b.ayn_fd);
    for (int i = 0; i < 2; i++) if (b.touch_fd[i] >= 0) close(b.touch_fd[i]);
    unlink(state_path);
    return 0;
}
