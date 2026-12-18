#pragma once

#include <android/log.h>
#include <cstdarg>

#define LAYLA_LOG_TAG "LaylaOpen"

inline void layla_vlog(int prio, const char * fmt, va_list args) {
    __android_log_vprint(prio, LAYLA_LOG_TAG, fmt, args);
}

inline void LOGi(const char * fmt, ...) {
    va_list args;
    va_start(args, fmt);
    layla_vlog(ANDROID_LOG_INFO, fmt, args);
    va_end(args);
}

inline void LOGw(const char * fmt, ...) {
    va_list args;
    va_start(args, fmt);
    layla_vlog(ANDROID_LOG_WARN, fmt, args);
    va_end(args);
}

inline void LOGe(const char * fmt, ...) {
    va_list args;
    va_start(args, fmt);
    layla_vlog(ANDROID_LOG_ERROR, fmt, args);
    va_end(args);
}
