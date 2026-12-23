// SPDX-License-Identifier: Apache-2.0
// Purpose: Check cursor and scroll motion on the host without opening input devices.

#define main thor_mouse_main
#include "thor-mouse.c"
#undef main

// Optimized Zig builds define NDEBUG even for host tests.
#undef NDEBUG
#include <assert.h>

static void report(struct bridge *b, int lx, int ly, int rx, int ry) {
    b->ax[ABS_X] = lx;
    b->ax[ABS_Y] = ly;
    b->ax[ABS_Z] = rx;
    b->ax[ABS_RZ] = ry;
    report_sticks(b);
}

static void curve(void) {
    assert(deadzone == 0.02 && pointer_speed == 1000 && scroll_speed == 240);
    assert(stick_speed(0.02) == 0);
    assert(fabs(stick_speed(0.25) * 3200 - 61.367) < 0.001);
    assert(fabs(stick_speed(0.375) * 3200 - 230.789) < 0.001);
    assert(fabs(stick_speed(0.50) * 3200 - 580.120) < 0.001);
    assert(fabs(stick_speed(0.75) * 3200 - 1946.065) < 0.001);
    assert(stick_speed(0.90) == 1 && stick_speed(1.42) == 1);
    assert(hold_scale(0.25, 0) == 1 && hold_scale(0.375, 0) == 0.9);
    assert(hold_scale(0.50, 128) == 0.8 && hold_scale(1, 448) == 0.9 && hold_scale(1, 768) == 1);

    const double zones[] = {0, 0.02, 0.4, 0.45, 0.6, 0.9};
    for (size_t i = 0; i < sizeof(zones) / sizeof(zones[0]); i++) {
        deadzone = zones[i];
        double last = 0;
        for (int axis = 0; axis <= AXIS_MAX; axis++) {
            double radius = axis / AXIS_MAX;
            double speed = stick_speed(radius);
            assert(speed >= last && speed <= 1);
            if (radius <= deadzone) assert(speed == 0);
            last = speed;
        }
        assert(last == 1);
    }
    deadzone = 0.02;
}

static void independent_holds(void) {
    struct bridge b = {.rotation = {1}};
    report(&b, 8191, 0, 0, 0);
    stick_motion(&b, 1000);
    assert(!b.left.held_ms && b.acc_x > 0);
    report(&b, 32767, 0, 0, 0);
    for (int i = 0; i < 448; i++) {
        report_sticks(&b);
        stick_motion(&b, 1);
    }
    assert(b.left.held_ms == 448 && !b.right.held_ms);
    report(&b, 32767, 0, 0, -32767);
    for (int i = 0; i < 40; i++) stick_motion(&b, 8);
    assert(b.left.held_ms == 768 && b.right.held_ms == 320);
    report(&b, -32767, 0, 0, -32767);
    assert(!b.left.held_ms && b.right.held_ms == 320 && !b.acc_x);
    struct stick_motion m = stick_motion(&b, 8);
    assert(m.dx == -20 && fabs(m.dx + b.acc_x + 20.48) < 1e-10);
    assert(b.left.held_ms == 8 && b.right.held_ms == 328);

    // A center crossing and return can arrive before the next tick.
    int pass[2];
    assert(pipe(pass) == 0);
    b.pass = pass[1];
    trackpad_event(&b, 1, EV_ABS, ABS_RZ, 0);
    trackpad_event(&b, 1, EV_SYN, SYN_REPORT, 0);
    trackpad_event(&b, 1, EV_ABS, ABS_RZ, -32767);
    trackpad_event(&b, 1, EV_SYN, SYN_REPORT, 0);
    close(pass[1]);
    struct input_event syn[3];
    assert(read(pass[0], syn, sizeof(syn)) == 2 * (ssize_t)sizeof(*syn));
    close(pass[0]);
    assert(b.left.held_ms == 8 && !b.right.held_ms && !b.acc_w);
    stick_motion(&b, 768);
    report(&b, -32767, 0, 32767, 0);
    assert(b.left.held_ms == 768 && !b.right.held_ms);
    report(&b, -8191, 0, 32767, 0);
    assert(!b.left.held_ms);
    report(&b, 0, 0, 0, 0);
    m = stick_motion(&b, 8);
    assert(!m.dx && !m.dy && !m.wheel && !m.horizontal && !sticks_active(&b));
    assert(!b.acc_x && !b.acc_y && !b.acc_w && !b.acc_h);
}

static void muted_hold_and_reset(void) {
    struct bridge b = {.rotation = {1}, .pad = -1};
    deadzone = 0.4;
    report(&b, 0, 0, 10000, 0);
    assert(!sticks_active(&b) && sticks_need_tick(&b));
    long last = 0;
    for (int i = 1; i <= 96; i++) {
        assert(!trackpad_motion(&b, &last, i * 8).horizontal);
    }
    assert(!sticks_need_tick(&b) && b.right.held_ms == 768 && last == 0);
    report(&b, 0, 0, 32767, 0);
    assert(trackpad_motion(&b, &last, 768 + 80).horizontal == 1);
    assert(b.acc_h == 920);

    struct bridge mouse = {.rotation = {1}};
    report(&mouse, 10000, 0, 0, 0);
    long mouse_last = 0;
    for (int i = 1; i <= 96; i++) tick(&mouse, &mouse_last, i * 8);
    assert(mouse.left.held_ms == 768 && !mouse_last && !mouse.last_mouse_ms);
    deadzone = 0.02;
    report(&b, 32767, 0, 32767, 0);
    stick_motion(&b, 8);
    assert(b.acc_x && b.acc_h);
    b.rotation[0] = 0;
    stick_motion(&b, 8);
    assert(!b.acc_x && !b.acc_h && b.acc_y && b.acc_w);
    handle(&b, &(struct input_event){.type = EV_SYN, .code = SYN_DROPPED});
    handle(&b, &(struct input_event){.type = EV_ABS, .code = ABS_Z, .value = 32767});
    assert(b.sticks_dropped && !b.ax[ABS_Z] && !sticks_active(&b));
    assert(!b.acc_y && !b.acc_w && !b.left.held_ms && !b.right.held_ms);
}

static void wheel_axes(void) {
    const double limits[] = {240, 60, 12, 1, 0};
    for (size_t i = 0; i < sizeof(limits) / sizeof(limits[0]); i++) {
        scroll_speed = limits[i];
        struct bridge h = {.rotation = {1}}, v = {.rotation = {1}};
        report(&h, 0, 0, 32767, 0);
        report(&v, 0, 0, 0, -32767);
        assert(sticks_active(&h) == (scroll_speed > 0));
        if (!scroll_speed) {
            long last = 0;
            tick(&h, &last, 8);
            assert(!h.last_mouse_ms);
            report(&h, 32767, 0, 32767, 0);
            assert(sticks_active(&h));
            report(&h, 0, 0, 32767, 0);
        }
        int total = 0;
        for (int n = 1; n <= 96 + 125; n++) {
            struct stick_motion x = stick_motion(&h, 8), y = stick_motion(&v, 8);
            assert(!x.wheel && !y.horizontal && x.horizontal == y.wheel);
            assert(h.acc_h == v.acc_w && fabs(h.acc_h) < 1000);
            assert(x.horizontal >= 0 && x.horizontal <= 2);
            if (n > 96) total += x.horizontal;
        }
        assert(total == scroll_speed);
        report(&h, 0, 0, -32767, 0);
        report(&v, 0, 0, 0, 32767);
        for (int n = 1; n <= 80; n++) {
            long dt = n % 17 + 1;
            struct stick_motion x = stick_motion(&h, dt), y = stick_motion(&v, dt);
            assert(x.horizontal == y.wheel && x.horizontal <= 0 && h.acc_h == v.acc_w);
        }
    }
    scroll_speed = 240;
}

static void rotation_and_carry(void) {
    struct bridge b = {.rotation = {0}};
    report(&b, 32767, -32767, 32767, 0);
    struct stick_motion m = stick_motion(&b, 1000);
    assert(m.dx == 2262 && m.dy == 2262 && m.wheel == -240 && !m.horizontal);
    report(&b, 0, 0, -32767, -32767);
    m = stick_motion(&b, 1000);
    assert(m.horizontal == 169 && m.wheel == 169 && !m.dx && !m.dy);
    assert(fabs(hypot(m.horizontal + b.acc_h / 1000, m.wheel + b.acc_w / 1000) - 240) < 1e-10);

    pointer_speed = 500;
    report(&b, 32767, 0, 0, 32767);
    m = stick_motion(&b, 1000);
    assert(m.dy == 1600 && m.horizontal == -240);
    pointer_speed = 1000;
    report(&b, 500, 500, 500, 500);
    m = stick_motion(&b, 8);
    assert(sticks_active(&b) && !m.dx && !m.dy && !m.wheel && !m.horizontal);
    assert(b.acc_x < 0 && b.acc_x == -b.acc_y && b.acc_h == b.acc_w && b.acc_w < 0);
    report(&b, 0, 0, 0, 0);
    assert(!b.acc_x && !b.acc_y && !b.acc_w && !b.acc_h);
}

static void rotated_wheel_timing(void) {
    for (int rotation = 0; rotation < 4; rotation++) {
        struct bridge h = {.rotation = {rotation}}, v = {.rotation = {rotation}};
        for (int i = 1; i <= 500; i++) {
            int tilt = i <= 250 ? i * 131 : (i - 500) * 131;
            report(&h, 0, 0, tilt, 0);
            report(&v, 0, 0, 0, -tilt);
            long dt = i % 13 + 1;
            struct stick_motion x = stick_motion(&h, dt), y = stick_motion(&v, dt);
            assert(x.horizontal == y.wheel && x.wheel == -y.horizontal);
            assert(h.acc_h == v.acc_w && h.acc_w == -v.acc_h);
            assert(h.right.held_ms == v.right.held_ms);
        }
    }
}

static void wheel_events(void) {
    long last = 0;
    assert(stick_dt_ms(&last, 80) == 8);
    assert(stick_dt_ms(&last, 180) == 100);
    assert(stick_dt_ms(&last, 281) == 8);
    struct bridge b = {.rotation = {1}};
    trackpad_motion(&b, &last, 300);
    report(&b, 0, 0, 0, 32767);
    assert(trackpad_motion(&b, &last, 380).wheel == -1);
    assert(b.acc_w == -536);

    int fds[2];
    assert(pipe(fds) == 0);
    b.mouse = fds[1];
    report(&b, 0, 0, 0, 0);
    report(&b, 0, 0, 32767, 32767);
    tick(&b, &last, 388);
    close(fds[1]);
    struct input_event events[4];
    assert(read(fds[0], events, sizeof(events)) == 3 * (ssize_t)sizeof(*events));
    close(fds[0]);
    assert(events[0].type == EV_REL && events[0].code == REL_WHEEL && events[0].value == -1);
    assert(events[1].type == EV_REL && events[1].code == REL_HWHEEL && events[1].value == 1);
    assert(events[2].type == EV_SYN && events[2].code == SYN_REPORT);
}

int main(void) {
    curve();
    independent_holds();
    muted_hold_and_reset();
    wheel_axes();
    rotation_and_carry();
    rotated_wheel_timing();
    wheel_events();
    return 0;
}
