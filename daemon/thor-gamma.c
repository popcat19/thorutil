// Purpose: Apply upper shadow curves on Thor .377 and restore on heartbeat
// loss.
#include <dlfcn.h>
#include <drm/drm.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/file.h>
#include <sys/ioctl.h>
#include <sys/system_properties.h>
#include <time.h>
#include <unistd.h>

// .377 SDM uses three 1024-sample RGB planes. DRM packs pairs and orders the
// planes G,B,R.
typedef struct {
  uint32_t flags, count, extra, rgb[3][1024];
} Lut;
typedef struct {
  uint64_t flags;
  uint32_t pairs[3][512];
} Blob;
typedef struct {
  uint8_t on, cut, trim[3], strength;
} Request;
_Static_assert(sizeof(Request) == 6 && sizeof(Lut) == 12300 &&
                   sizeof(Blob) == 6152,
               "Thor GC ABI");
static uint64_t ctx;
static int (*finish)(uint64_t, uint32_t);
static int (*set_gc)(uint64_t, uint32_t, uint32_t, const Lut *);
static int card;
static unsigned char pcc[2][144];
static int has_pcc[2];
static volatile sig_atomic_t stop;
static void stopping(int s) {
  (void)s;
  stop = 1;
}
static int64_t now(void) {
  struct timespec t;
  clock_gettime(CLOCK_BOOTTIME, &t);
  return t.tv_sec * 1000LL + t.tv_nsec / 1000000;
}
static int valid(Request q) {
  return q.on <= 1 && q.cut >= 48 && q.cut <= 160 && !(q.cut % 4) &&
         q.trim[0] <= 24 && q.trim[1] <= 24 && q.trim[2] <= 24 &&
         q.strength >= 1 && q.strength <= 100;
}
static void shape(Request q, Lut *lut, Blob *expected) {
  *lut = (Lut){.count = 1024};
  *expected = (Blob){0};
  unsigned end = q.cut * 4, peak = end / 3;
  for (unsigned i = 0; i < 1024; i++) {
    unsigned weight = i < peak ? 2 * i : i < end ? end - i : 0;
    for (unsigned c = 0; c < 3; c++) {
      unsigned v = i - (weight * q.trim[c] * q.strength + 10000) / 20000;
      lut->rgb[c][i] = v;
      expected->pairs[(c + 2) % 3][i / 2] |= v << ((i % 2) * 16);
    }
  }
}
static int read_blob(uint32_t id, void *data, size_t length) {
  struct drm_mode_get_blob blob = {
      .blob_id = id, .length = length, .data = (uintptr_t)data};
  return id && !ioctl(card, DRM_IOCTL_MODE_GETPROPBLOB, &blob) &&
         blob.length == length;
}
static int matches(int first, const Blob *want) {
  for (unsigned k = 0; k < 2; k++) {
    struct drm_mode_crtc crtc = {.crtc_id = k ? 243 : 181};
    if (ioctl(card, DRM_IOCTL_MODE_GETCRTC, &crtc) || !crtc.mode_valid ||
        crtc.mode.hdisplay != 1080 || crtc.mode.vdisplay != (k ? 1240 : 1920))
      return 0;
    uint32_t keys[96];
    uint64_t values[96];
    struct drm_mode_obj_get_properties props = {
        .obj_id = crtc.crtc_id,
        .obj_type = DRM_MODE_OBJECT_CRTC,
        .count_props = 96,
        .props_ptr = (uintptr_t)keys,
        .prop_values_ptr = (uintptr_t)values};
    if (ioctl(card, DRM_IOCTL_MODE_OBJ_GETPROPERTIES, &props) ||
        props.count_props > 96)
      return 0;
    int seen = 0;
    for (unsigned i = 0; i < props.count_props; i++) {
      unsigned key = keys[i];
      uint64_t value = values[i];
      if (key == 209 || key == 218 || key == 219) {
        if (value)
          return 0;
        seen++;
        continue;
      }
      if (key != 210 && key != 211)
        continue;
      seen++;
      if (first) {
        struct drm_mode_get_property prop = {.prop_id = key};
        if (ioctl(card, DRM_IOCTL_MODE_GETPROPERTY, &prop) ||
            strcmp(prop.name,
                   key == 210 ? "SDE_DSPP_PCC_V4" : "SDE_DSPP_GC_V1"))
          return 0;
      }
      if (key == 210) {
        if (first)
          has_pcc[k] = value != 0;
        if (has_pcc[k] != (value != 0))
          return 0;
        if (!value)
          continue;
        unsigned char data[144];
        if (!read_blob(value, data, sizeof(data)))
          return 0;
        if (first)
          memcpy(pcc[k], data, sizeof(data));
        else if (memcmp(pcc[k], data, sizeof(data)))
          return 0;
      } else if (!k && want) {
        Blob b;
        if (!read_blob(value, &b, sizeof(b)) || b.flags > 1 ||
            memcmp(b.pairs, want->pairs, sizeof(b.pairs)))
          return 0;
      } else if (value)
        return 0;
    }
    if (seen != 5)
      return 0;
  }
  return 1;
}
static int open_api(void) {
  void *lib =
      dlopen("/vendor/lib64/libsdm-disp-vndapis.so", RTLD_NOW | RTLD_LOCAL);
  if (!lib)
    return 0;
  const char **driver = dlsym(lib, "kDefaultDriver");
  int (*init)(uint64_t *, uint32_t) = dlsym(lib, "disp_api_init");
  int (*enumerate)(uint64_t, uint64_t *) =
      dlsym(lib, "disp_api_get_display_id");
  int (*get_gc)(uint64_t, uint32_t, uint32_t *, Lut *) =
      dlsym(lib, "disp_api_get_global_gclut_config");
  set_gc = dlsym(lib, "disp_api_set_global_gclut_config");
  finish = dlsym(lib, "disp_api_deinit");
  if (!driver || strcmp(*driver, "/dev/vndbinder") || !init || !finish ||
      !enumerate || !get_gc || !set_gc || init(&ctx, 0))
    return 0;
  uint64_t ids[16];
  memset(ids, 255, sizeof(ids));
  int ready = !enumerate(ctx, ids) && ids[1] == 0 && ids[4] == 3;
  for (unsigned id = 0; ready && id <= 3; id += 3) {
    Lut l = {0};
    uint32_t on = ~0u;
    int rc = get_gc(ctx, id, &on, &l);
    ready = rc == 7 || (!rc && !on);
  }
  if (!ready)
    finish(ctx, 0);
  return ready;
}
static int apply(int enable, const Lut *lut, const Blob *expected) {
  if (set_gc(ctx, 0, enable, enable ? lut : NULL))
    return 0;
  for (int i = 0; i < 15; i++) {
    usleep(20000);
    if (matches(0, enable ? expected : NULL))
      return 1;
  }
  return 0;
}
static int run(int profile) {
  int64_t end = profile ? INT64_MAX : now() + 300000;
  Request previous = {0};
  Blob expected = {0};
  Lut lut;
  int touched = 0;
  while (!stop && now() < end) {
    struct pollfd p = {.fd = STDIN_FILENO, .events = POLLIN};
    Request q;
    if (poll(&p, 1, 1500) != 1 ||
        read(STDIN_FILENO, &q, sizeof(q)) != sizeof(q) || !valid(q) || stop ||
        now() >= end)
      break;
    if (!matches(0, previous.on ? &expected : NULL))
      break;
    if (memcmp(&previous, &q, sizeof(q)) && (q.on || previous.on)) {
      touched = 1;
      shape(q, &lut, &expected);
      if (!apply(q.on, &lut, &expected))
        break;
      touched = q.on;
    }
    previous = q;
    if (write(STDOUT_FILENO, "Y", 1) != 1)
      break;
  }
  if (touched && !apply(0, NULL, NULL) && !apply(0, NULL, NULL))
    return 1;
  return !matches(0, NULL);
}
int main(int argc, char **argv) {
  if (argc > 2 || (argc == 2 && strcmp(argv[1], "--profile")))
    return 2;
  char build[PROP_VALUE_MAX];
  __system_property_get("ro.build.display.id", build);
  if (strcmp(build, "Thor_V1.0.0.377_20260206_165408_user"))
    return 2;
  signal(SIGPIPE, SIG_IGN);
  signal(SIGTERM, stopping);
  signal(SIGINT, stopping);
  signal(SIGHUP, stopping);
  card = open("/dev/dri/card0", O_RDONLY | O_CLOEXEC);
  // SDM client deinit invalidates concurrent connections on this firmware.
  if (card < 0 || flock(card, LOCK_EX | LOCK_NB) || !matches(1, NULL) ||
      !open_api())
    return 3;
  int result = run(argc == 2);
  int rc = finish(ctx, 0);
  close(card);
  return result || rc;
}
