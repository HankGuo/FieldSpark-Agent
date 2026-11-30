// Fallback stub when Qualcomm QAIRT proprietary headers (qnn-include/) are absent.
// Universal arm64-v8a CPU builds (e.g. Nokia X6 Snapdragon 636 baseline) always use the
// ggml CPU vision path, so returning unavailable here matches runtime behaviour identically.

#include "qnn_vit.h"

namespace qnnvit {

int init(const char *, const char *, int) {
    return -1;
}

bool runtime_available() {
    return false;
}

bool ready() {
    return false;
}

void shutdown() {
}

int encode_rgba(const uint8_t *, int, int) {
    return -1;
}

const float * take_pending(int * n_tokens) {
    if (n_tokens) {
        *n_tokens = 0;
    }
    return nullptr;
}

}  // namespace qnnvit
