// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

#pragma once

#include <cstdint>
#include <functional>
#include <string>
#include <unordered_set>
#include <vector>

namespace lf_archive {

constexpr int RESULT_OK = 0;
constexpr int RESULT_FALLBACK_JVM = 1;
constexpr int RESULT_CANCELLED = 2;
constexpr int RESULT_ERROR = -1;

// Return false from ProgressFn to request immediate cancellation.
using ProgressFn = std::function<bool(const char* currentFile, uint64_t bytesProcessed, uint64_t totalBytes)>;
using EntryDoneFn = std::function<void(const std::string& entryPath)>;

std::string hardware_summary();

int extract_zip_parallel(
    const std::string& archivePath,
    const std::string& destDir,
    const std::unordered_set<std::string>& completedEntries,
    const ProgressFn& progressCb,
    const EntryDoneFn& entryDoneCb,
    std::string& errorOut
);

int verify_zip_parallel(
    const std::string& archivePath,
    const ProgressFn& progressCb,
    std::string& errorOut
);

// levelIndex: 0=STORE, 1=FAST, 2=NORMAL, 3=MAXIMUM, 4=ULTRA
int compress_zip_parallel(
    const std::vector<std::string>& sourcePaths,
    const std::string& outputPath,
    int levelIndex,
    const ProgressFn& progressCb,
    std::string& errorOut
);

uint32_t crc32_hw(uint32_t prevCrc, const uint8_t* data, size_t len);
uint32_t crc32_combine_hw(uint32_t crc1, uint32_t crc2, uint64_t len2);

// Raw deflate block for parallel GZIP (.tar.gz): level 1..9, isFinal uses Z_FINISH else Z_SYNC_FLUSH.
bool deflate_raw_block(
    const uint8_t* input,
    size_t len,
    int level,
    bool isFinal,
    std::vector<uint8_t>& outBytes
);

} // namespace lf_archive
