// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

#include "zip_core.hpp"
#include "libdeflate.h"

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstring>
#include <dirent.h>
#include <fcntl.h>
#include <mutex>
#include <queue>
#include <sstream>
#include <sys/stat.h>
#include <sys/types.h>
#include <thread>
#include <unistd.h>
#include <zlib.h>

#if defined(__linux__) && (defined(__aarch64__) || defined(__arm__))
#include <sys/auxv.h>
#endif

namespace lf_archive {

namespace {

constexpr uint32_t SIG_LOCAL_HEADER = 0x04034b50u;
constexpr uint32_t SIG_DATA_DESC    = 0x08074b50u;
constexpr uint32_t SIG_CD_HEADER    = 0x02014b50u;
constexpr uint32_t SIG_EOCD         = 0x06054b50u;
constexpr uint32_t SIG_ZIP64_EOCD   = 0x06064b50u;
constexpr uint32_t SIG_ZIP64_LOC    = 0x07064b50u;

constexpr size_t STREAM_CHUNK_BYTES     = 512u * 1024u;
constexpr size_t ONE_SHOT_EXTRACT_LIMIT = 32u * 1024u * 1024u;
constexpr size_t COMPRESS_ONE_SHOT_LIMIT = 8u * 1024u * 1024u;
constexpr size_t COMPRESS_BLOCK_BYTES   = 1024u * 1024u;
constexpr size_t WRITER_BUFFER_BYTES    = 1024u * 1024u;

inline uint16_t read_le16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}

inline uint32_t read_le32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

inline uint64_t read_le64(const uint8_t* p) {
    return static_cast<uint64_t>(read_le32(p)) |
           (static_cast<uint64_t>(read_le32(p + 4)) << 32);
}

inline void write_le16(uint8_t* p, uint16_t v) {
    p[0] = static_cast<uint8_t>(v & 0xFFu);
    p[1] = static_cast<uint8_t>((v >> 8) & 0xFFu);
}

inline void write_le32(uint8_t* p, uint32_t v) {
    p[0] = static_cast<uint8_t>(v & 0xFFu);
    p[1] = static_cast<uint8_t>((v >> 8) & 0xFFu);
    p[2] = static_cast<uint8_t>((v >> 16) & 0xFFu);
    p[3] = static_cast<uint8_t>((v >> 24) & 0xFFu);
}

inline void write_le64(uint8_t* p, uint64_t v) {
    write_le32(p, static_cast<uint32_t>(v & 0xFFFFFFFFu));
    write_le32(p + 4, static_cast<uint32_t>((v >> 32) & 0xFFFFFFFFu));
}

bool pread_all(int fd, void* dst, size_t len, uint64_t offset) {
    auto* out = static_cast<uint8_t*>(dst);
    size_t done = 0;
    while (done < len) {
        ssize_t r = ::pread(fd, out + done, len - done, static_cast<off_t>(offset + done));
        if (r < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        if (r == 0) return false;
        done += static_cast<size_t>(r);
    }
    return true;
}

bool write_all(int fd, const void* src, size_t len) {
    const auto* in = static_cast<const uint8_t*>(src);
    size_t done = 0;
    while (done < len) {
        ssize_t w = ::write(fd, in + done, len - done);
        if (w < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        done += static_cast<size_t>(w);
    }
    return true;
}

std::string errno_msg(const std::string& prefix) {
    return prefix + ": " + std::strerror(errno);
}

int clamped_threads() {
    unsigned hw = std::thread::hardware_concurrency();
    if (hw == 0) hw = 4;
    return static_cast<int>(std::clamp<unsigned>(hw, 2u, 8u));
}

std::string normalize_slash(std::string s) {
    for (char& c : s) {
        if (c == '\\') c = '/';
    }
    return s;
}

bool is_safe_relative_entry(const std::string& normalized, std::vector<std::string>& outParts) {
    outParts.clear();
    if (normalized.empty() || normalized.front() == '/') return false;
    size_t start = 0;
    while (start < normalized.size()) {
        size_t slash = normalized.find('/', start);
        std::string seg = (slash == std::string::npos)
            ? normalized.substr(start)
            : normalized.substr(start, slash - start);
        if (!seg.empty()) {
            if (seg == "..") return false;
            if (seg == ".") continue;
            outParts.push_back(std::move(seg));
        }
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    return !outParts.empty();
}

bool mkdirs_p(const std::string& dirPath, std::string& errOut) {
    if (dirPath.empty() || dirPath == "/") return true;
    struct stat st{};
    if (::stat(dirPath.c_str(), &st) == 0) {
        if (S_ISDIR(st.st_mode)) return true;
        errOut = "Path exists and is not a directory: " + dirPath;
        return false;
    }
    std::string current;
    size_t i = 0;
    if (dirPath[0] == '/') {
        current = "/";
        i = 1;
    }
    while (i < dirPath.size()) {
        size_t next = dirPath.find('/', i);
        std::string seg = (next == std::string::npos) ? dirPath.substr(i) : dirPath.substr(i, next - i);
        if (!seg.empty()) {
            if (current.empty() || current.back() == '/') {
                current += seg;
            } else {
                current += "/" + seg;
            }
            if (::mkdir(current.c_str(), 0755) != 0 && errno != EEXIST) {
                errOut = errno_msg("mkdir failed (" + current + ")");
                return false;
            }
        }
        if (next == std::string::npos) break;
        i = next + 1;
    }
    if (::stat(dirPath.c_str(), &st) != 0 || !S_ISDIR(st.st_mode)) {
        errOut = "Could not create directory: " + dirPath;
        return false;
    }
    return true;
}

// Convert DOS date/time to UTC epoch seconds (approximate local-time -> epoch, matching standard zip tools).
int64_t dos_to_epoch(uint16_t dosTime, uint16_t dosDate) {
    if (dosDate == 0 && dosTime == 0) return 0;
    struct tm t{};
    t.tm_sec  = (dosTime & 0x1F) * 2;
    t.tm_min  = (dosTime >> 5) & 0x3F;
    t.tm_hour = (dosTime >> 11) & 0x1F;
    t.tm_mday = dosDate & 0x1F;
    t.tm_mon  = ((dosDate >> 5) & 0x0F) - 1;
    t.tm_year = ((dosDate >> 9) & 0x7F) + 80;
    t.tm_isdst = -1;
    time_t res = ::mktime(&t);
    return res > 0 ? static_cast<int64_t>(res) : 0;
}

void epoch_to_dos(time_t mtime, uint16_t& dosTime, uint16_t& dosDate) {
    struct tm t{};
    if (mtime <= 0 || ::localtime_r(&mtime, &t) == nullptr) {
        dosTime = 0;
        dosDate = (1 << 5) | 1; // 1980-01-01
        return;
    }
    int year = t.tm_year - 80;
    if (year < 0) year = 0;
    if (year > 127) year = 127;
    dosTime = static_cast<uint16_t>(
        ((t.tm_hour & 0x1F) << 11) |
        ((t.tm_min & 0x3F) << 5) |
        ((t.tm_sec / 2) & 0x1F)
    );
    dosDate = static_cast<uint16_t>(
        ((year & 0x7F) << 9) |
        (((t.tm_mon + 1) & 0x0F) << 5) |
        (t.tm_mday & 0x1F)
    );
}

void apply_mtime(const std::string& path, int64_t epochSec) {
    if (epochSec <= 0) return;
    struct timespec times[2]{};
    times[0].tv_nsec = UTIME_OMIT;
    times[1].tv_sec = static_cast<time_t>(epochSec);
    times[1].tv_nsec = 0;
    ::utimensat(AT_FDCWD, path.c_str(), times, 0);
}

struct ZipCdEntry {
    std::string normName;
    std::string targetPath;
    std::string displayName;
    uint16_t flags = 0;
    uint16_t method = 0;
    uint16_t dosTime = 0;
    uint16_t dosDate = 0;
    uint32_t crc32 = 0;
    uint64_t compressedSize = 0;
    uint64_t uncompressedSize = 0;
    uint64_t localHeaderOffset = 0;
    bool isDirectory = false;
};

int parse_zip_central_directory(
    int fd,
    const std::string& destDir,
    bool resolvePaths,
    std::vector<ZipCdEntry>& outEntries,
    uint64_t& outTotalBytes,
    std::string& errorOut
) {
    struct stat st{};
    if (::fstat(fd, &st) != 0 || st.st_size < 22) {
        errorOut = "Invalid or unreadable ZIP file";
        return RESULT_ERROR;
    }
    const uint64_t fileSize = static_cast<uint64_t>(st.st_size);
    const size_t tailLen = static_cast<size_t>(std::min<uint64_t>(fileSize, 65557ull));
    const uint64_t tailStart = fileSize - tailLen;
    std::vector<uint8_t> tail(tailLen);
    if (!pread_all(fd, tail.data(), tailLen, tailStart)) {
        errorOut = errno_msg("Failed to read ZIP EOCD");
        return RESULT_ERROR;
    }

    int64_t eocdIdx = -1;
    for (int64_t i = static_cast<int64_t>(tailLen) - 22; i >= 0; --i) {
        if (read_le32(&tail[i]) == SIG_EOCD) {
            uint16_t commentLen = read_le16(&tail[i + 20]);
            if (static_cast<size_t>(i) + 22u + commentLen == tailLen) {
                eocdIdx = i;
                break;
            }
        }
    }
    if (eocdIdx < 0) {
        errorOut = "ZIP End of Central Directory not found";
        return RESULT_ERROR;
    }

    const uint8_t* eocd = &tail[eocdIdx];
    const uint16_t diskNum = read_le16(eocd + 4);
    const uint16_t cdDisk  = read_le16(eocd + 6);
    if (diskNum != 0 || cdDisk != 0) {
        return RESULT_FALLBACK_JVM; // Multi-volume / split ZIP
    }

    uint64_t cdEntries = read_le16(eocd + 10);
    uint64_t cdSize    = read_le32(eocd + 12);
    uint64_t cdOffset  = read_le32(eocd + 16);
    const uint64_t eocdAbsOffset = tailStart + static_cast<uint64_t>(eocdIdx);

    if (cdEntries == 0xFFFFu || read_le16(eocd + 8) == 0xFFFFu ||
        cdSize == 0xFFFFFFFFu || cdOffset == 0xFFFFFFFFu) {
        if (eocdAbsOffset < 20) {
            errorOut = "Invalid ZIP64 locator offset";
            return RESULT_ERROR;
        }
        uint8_t loc[20]{};
        if (!pread_all(fd, loc, sizeof(loc), eocdAbsOffset - 20)) {
            errorOut = errno_msg("Failed to read ZIP64 locator");
            return RESULT_ERROR;
        }
        if (read_le32(loc) != SIG_ZIP64_LOC) {
            errorOut = "Missing ZIP64 EOCD locator";
            return RESULT_ERROR;
        }
        if (read_le32(loc + 4) != 0 || read_le32(loc + 16) != 1) {
            return RESULT_FALLBACK_JVM;
        }
        uint64_t zip64Off = read_le64(loc + 8);
        uint8_t z64[56]{};
        if (!pread_all(fd, z64, sizeof(z64), zip64Off)) {
            errorOut = errno_msg("Failed to read ZIP64 EOCD");
            return RESULT_ERROR;
        }
        if (read_le32(z64) != SIG_ZIP64_EOCD) {
            errorOut = "Invalid ZIP64 EOCD signature";
            return RESULT_ERROR;
        }
        if (read_le32(z64 + 16) != 0 || read_le32(z64 + 20) != 0) {
            return RESULT_FALLBACK_JVM;
        }
        cdEntries = read_le64(z64 + 32);
        cdSize    = read_le64(z64 + 40);
        cdOffset  = read_le64(z64 + 48);
    }

    if (cdOffset + cdSize > fileSize) {
        errorOut = "Corrupt ZIP Central Directory bounds";
        return RESULT_ERROR;
    }

    std::vector<uint8_t> cd(cdSize);
    if (cdSize > 0 && !pread_all(fd, cd.data(), cdSize, cdOffset)) {
        errorOut = errno_msg("Failed to read ZIP Central Directory");
        return RESULT_ERROR;
    }

    outEntries.clear();
    outEntries.reserve(static_cast<size_t>(std::min<uint64_t>(cdEntries, 100000ull)));
    outTotalBytes = 0;

    std::string cleanDest = destDir;
    while (cleanDest.size() > 1 && cleanDest.back() == '/') cleanDest.pop_back();

    size_t pos = 0;
    std::vector<std::string> parts;
    for (uint64_t idx = 0; idx < cdEntries; ++idx) {
        if (pos + 46 > cd.size()) {
            errorOut = "Truncated ZIP Central Directory entry";
            return RESULT_ERROR;
        }
        const uint8_t* h = &cd[pos];
        if (read_le32(h) != SIG_CD_HEADER) {
            errorOut = "Invalid Central Directory entry signature";
            return RESULT_ERROR;
        }
        const uint16_t flags       = read_le16(h + 8);
        const uint16_t method      = read_le16(h + 10);
        const uint16_t dosTime     = read_le16(h + 12);
        const uint16_t dosDate     = read_le16(h + 14);
        const uint32_t crc         = read_le32(h + 16);
        const uint32_t comp32      = read_le32(h + 20);
        const uint32_t uncomp32    = read_le32(h + 24);
        const uint16_t nameLen     = read_le16(h + 28);
        const uint16_t extraLen    = read_le16(h + 30);
        const uint16_t commentLen  = read_le16(h + 32);
        const uint16_t diskStart   = read_le16(h + 34);
        const uint32_t extAttr     = read_le32(h + 38);
        const uint32_t localOff32  = read_le32(h + 42);

        if (pos + 46 + nameLen + extraLen + commentLen > cd.size()) {
            errorOut = "Truncated Central Directory metadata";
            return RESULT_ERROR;
        }

        if ((flags & 0x0001u) != 0) return RESULT_FALLBACK_JVM; // Encrypted
        if (method != 0 && method != 8) return RESULT_FALLBACK_JVM; // Non-STORE/DEFLATE (e.g. LZMA/BZIP2)
        if (diskStart != 0 && diskStart != 0xFFFFu) return RESULT_FALLBACK_JVM;

        uint64_t compSize = comp32;
        uint64_t uncompSize = uncomp32;
        uint64_t localOff = localOff32;
        uint32_t resolvedDisk = diskStart;

        const uint8_t* extra = h + 46 + nameLen;
        size_t epos = 0;
        while (epos + 4 <= extraLen) {
            uint16_t eid = read_le16(extra + epos);
            uint16_t esize = read_le16(extra + epos + 2);
            epos += 4;
            if (epos + esize > extraLen) break;
            if (eid == 0x0001u) {
                size_t zpos = 0;
                if (uncomp32 == 0xFFFFFFFFu && zpos + 8 <= esize) {
                    uncompSize = read_le64(extra + epos + zpos);
                    zpos += 8;
                }
                if (comp32 == 0xFFFFFFFFu && zpos + 8 <= esize) {
                    compSize = read_le64(extra + epos + zpos);
                    zpos += 8;
                }
                if (localOff32 == 0xFFFFFFFFu && zpos + 8 <= esize) {
                    localOff = read_le64(extra + epos + zpos);
                    zpos += 8;
                }
                if (diskStart == 0xFFFFu && zpos + 4 <= esize) {
                    resolvedDisk = read_le32(extra + epos + zpos);
                }
            }
            epos += esize;
        }
        if (resolvedDisk != 0) return RESULT_FALLBACK_JVM;

        std::string rawName(reinterpret_cast<const char*>(h + 46), nameLen);
        std::string normName = normalize_slash(rawName);
        if (!is_safe_relative_entry(normName, parts)) {
            if (normName == "." || normName == "./") {
                pos += 46 + nameLen + extraLen + commentLen;
                continue;
            }
            errorOut = "Unsafe ZIP entry path (Zip Slip): " + rawName;
            return RESULT_ERROR;
        }

        const bool endsWithSlash = !normName.empty() && normName.back() == '/';
        const uint32_t unixType = (extAttr >> 16) & 0xF000u;
        const bool isDir = endsWithSlash || (unixType == 0x4000u && uncompSize == 0);

        ZipCdEntry entry;
        entry.normName = normName;
        entry.displayName = parts.back();
        entry.flags = flags;
        entry.method = method;
        entry.dosTime = dosTime;
        entry.dosDate = dosDate;
        entry.crc32 = crc;
        entry.compressedSize = compSize;
        entry.uncompressedSize = uncompSize;
        entry.localHeaderOffset = localOff;
        entry.isDirectory = isDir;

        if (resolvePaths) {
            std::string rel;
            for (const auto& seg : parts) {
                if (!rel.empty()) rel += '/';
                rel += seg;
            }
            entry.targetPath = (cleanDest == "/") ? ("/" + rel) : (cleanDest + "/" + rel);
        }

        if (!isDir) {
            outTotalBytes += uncompSize;
        }
        outEntries.push_back(std::move(entry));
        pos += 46 + nameLen + extraLen + commentLen;
    }

    return RESULT_OK;
}

bool resolve_local_data_offset(int fd, uint64_t localOff, uint64_t& dataOffOut, std::string& errorOut) {
    uint8_t lh[30]{};
    if (!pread_all(fd, lh, sizeof(lh), localOff)) {
        errorOut = errno_msg("Failed to read ZIP local header");
        return false;
    }
    if (read_le32(lh) != SIG_LOCAL_HEADER) {
        errorOut = "Invalid ZIP local header signature";
        return false;
    }
    const uint16_t nameLen = read_le16(lh + 26);
    const uint16_t extraLen = read_le16(lh + 28);
    dataOffOut = localOff + 30ull + nameLen + extraLen;
    return true;
}

bool process_single_entry(
    int inFd,
    const ZipCdEntry& entry,
    bool writeOutput,
    libdeflate_decompressor* decompressor,
    std::atomic<uint64_t>& processedBytes,
    std::atomic<bool>& cancelFlag,
    std::string& errorOut
) {
    uint64_t dataOffset = 0;
    if (!resolve_local_data_offset(inFd, entry.localHeaderOffset, dataOffset, errorOut)) {
        return false;
    }

    int outFd = -1;
    if (writeOutput) {
        outFd = ::open(entry.targetPath.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
        if (outFd < 0) {
            errorOut = errno_msg("Failed to create file " + entry.targetPath);
            return false;
        }
    }

    auto cleanupOnFailure = [&]() {
        if (outFd >= 0) {
            ::close(outFd);
            outFd = -1;
            if (writeOutput) ::unlink(entry.targetPath.c_str());
        }
    };

    if (entry.uncompressedSize == 0) {
        if (outFd >= 0) {
            ::close(outFd);
            apply_mtime(entry.targetPath, dos_to_epoch(entry.dosTime, entry.dosDate));
        }
        return true;
    }

    if (entry.method == 0) {
        // STORE: chunked pread + HW CRC32 + sequential write
        const uint64_t toCopy = std::min(entry.compressedSize, entry.uncompressedSize);
        std::vector<uint8_t> buf(std::min<uint64_t>(toCopy, STREAM_CHUNK_BYTES));
        uint64_t offset = 0;
        uint32_t crc = 0;
        while (offset < toCopy) {
            if (cancelFlag.load(std::memory_order_relaxed)) {
                cleanupOnFailure();
                return false;
            }
            const size_t n = static_cast<size_t>(std::min<uint64_t>(buf.size(), toCopy - offset));
            if (!pread_all(inFd, buf.data(), n, dataOffset + offset)) {
                errorOut = errno_msg("Failed reading stored ZIP entry " + entry.normName);
                cleanupOnFailure();
                return false;
            }
            crc = libdeflate_crc32(crc, buf.data(), n);
            if (writeOutput && !write_all(outFd, buf.data(), n)) {
                errorOut = errno_msg("Failed writing " + entry.targetPath);
                cleanupOnFailure();
                return false;
            }
            offset += n;
            processedBytes.fetch_add(n, std::memory_order_relaxed);
        }
        if (crc != entry.crc32) {
            errorOut = "CRC-32 mismatch for " + entry.normName;
            cleanupOnFailure();
            return false;
        }
    } else if (entry.uncompressedSize <= ONE_SHOT_EXTRACT_LIMIT) {
        // DEFLATE <= 32 MB: NEON libdeflate one-shot inflate + HW CRC32
        std::vector<uint8_t> compBuf(entry.compressedSize);
        if (entry.compressedSize > 0 &&
            !pread_all(inFd, compBuf.data(), compBuf.size(), dataOffset)) {
            errorOut = errno_msg("Failed reading compressed ZIP entry " + entry.normName);
            cleanupOnFailure();
            return false;
        }
        if (cancelFlag.load(std::memory_order_relaxed)) {
            cleanupOnFailure();
            return false;
        }
        std::vector<uint8_t> outBuf(entry.uncompressedSize);
        size_t actualOut = 0;
        libdeflate_result res = libdeflate_deflate_decompress(
            decompressor,
            compBuf.data(),
            compBuf.size(),
            outBuf.data(),
            outBuf.size(),
            &actualOut
        );
        if (res != LIBDEFLATE_SUCCESS || actualOut != entry.uncompressedSize) {
            errorOut = "Deflate decompression failed for " + entry.normName;
            cleanupOnFailure();
            return false;
        }
        const uint32_t crc = libdeflate_crc32(0, outBuf.data(), outBuf.size());
        if (crc != entry.crc32) {
            errorOut = "CRC-32 mismatch for " + entry.normName;
            cleanupOnFailure();
            return false;
        }
        if (writeOutput) {
            size_t written = 0;
            while (written < outBuf.size()) {
                if (cancelFlag.load(std::memory_order_relaxed)) {
                    cleanupOnFailure();
                    return false;
                }
                const size_t chunk = std::min<size_t>(STREAM_CHUNK_BYTES, outBuf.size() - written);
                if (!write_all(outFd, outBuf.data() + written, chunk)) {
                    errorOut = errno_msg("Failed writing " + entry.targetPath);
                    cleanupOnFailure();
                    return false;
                }
                written += chunk;
                processedBytes.fetch_add(chunk, std::memory_order_relaxed);
            }
        } else {
            processedBytes.fetch_add(entry.uncompressedSize, std::memory_order_relaxed);
        }
    } else {
        // DEFLATE > 32 MB: bounded-RAM streaming inflate (zlib) + HW CRC32
        z_stream zs{};
        if (::inflateInit2(&zs, -MAX_WBITS) != Z_OK) {
            errorOut = "Failed to initialize zlib inflate for " + entry.normName;
            cleanupOnFailure();
            return false;
        }
        std::vector<uint8_t> inBuf(STREAM_CHUNK_BYTES);
        std::vector<uint8_t> outBuf(STREAM_CHUNK_BYTES);
        uint64_t compRead = 0;
        uint64_t totalOut = 0;
        uint32_t crc = 0;
        int zret = Z_OK;

        while (zret != Z_STREAM_END) {
            if (cancelFlag.load(std::memory_order_relaxed)) {
                ::inflateEnd(&zs);
                cleanupOnFailure();
                return false;
            }
            if (zs.avail_in == 0) {
                if (compRead >= entry.compressedSize) {
                    ::inflateEnd(&zs);
                    errorOut = "Truncated deflate stream for " + entry.normName;
                    cleanupOnFailure();
                    return false;
                }
                const size_t toRead = static_cast<size_t>(
                    std::min<uint64_t>(inBuf.size(), entry.compressedSize - compRead)
                );
                if (!pread_all(inFd, inBuf.data(), toRead, dataOffset + compRead)) {
                    ::inflateEnd(&zs);
                    errorOut = errno_msg("Failed reading ZIP entry " + entry.normName);
                    cleanupOnFailure();
                    return false;
                }
                compRead += toRead;
                zs.next_in = inBuf.data();
                zs.avail_in = static_cast<uInt>(toRead);
            }

            zs.next_out = outBuf.data();
            zs.avail_out = static_cast<uInt>(outBuf.size());
            zret = ::inflate(&zs, Z_NO_FLUSH);
            if (zret != Z_OK && zret != Z_STREAM_END) {
                ::inflateEnd(&zs);
                errorOut = "Zlib inflate error for " + entry.normName;
                cleanupOnFailure();
                return false;
            }
            const size_t produced = outBuf.size() - zs.avail_out;
            if (produced > 0) {
                crc = libdeflate_crc32(crc, outBuf.data(), produced);
                if (writeOutput && !write_all(outFd, outBuf.data(), produced)) {
                    ::inflateEnd(&zs);
                    errorOut = errno_msg("Failed writing " + entry.targetPath);
                    cleanupOnFailure();
                    return false;
                }
                totalOut += produced;
                processedBytes.fetch_add(produced, std::memory_order_relaxed);
            }
        }
        ::inflateEnd(&zs);
        if (totalOut != entry.uncompressedSize || crc != entry.crc32) {
            errorOut = "CRC-32 or size mismatch for " + entry.normName;
            cleanupOnFailure();
            return false;
        }
    }

    if (outFd >= 0) {
        ::close(outFd);
        apply_mtime(entry.targetPath, dos_to_epoch(entry.dosTime, entry.dosDate));
    }
    return true;
}

int run_parallel_read_op(
    const std::string& archivePath,
    const std::string& destDir,
    bool writeOutput,
    const std::unordered_set<std::string>& completedEntries,
    const ProgressFn& progressCb,
    const EntryDoneFn& entryDoneCb,
    std::string& errorOut
) {
    const int inFd = ::open(archivePath.c_str(), O_RDONLY);
    if (inFd < 0) {
        errorOut = errno_msg("Failed to open archive " + archivePath);
        return RESULT_ERROR;
    }

    std::vector<ZipCdEntry> entries;
    uint64_t totalBytes = 0;
    const int parseRes = parse_zip_central_directory(
        inFd, destDir, writeOutput, entries, totalBytes, errorOut
    );
    if (parseRes != RESULT_OK) {
        ::close(inFd);
        return parseRes;
    }

    if (writeOutput && !mkdirs_p(destDir, errorOut)) {
        ::close(inFd);
        return RESULT_ERROR;
    }

    std::vector<size_t> workIndices;
    workIndices.reserve(entries.size());
    std::atomic<uint64_t> processedBytes{0};

    // Pre-create all directories & parent directories on main thread to avoid mkdir races.
    if (writeOutput) {
        std::unordered_set<std::string> createdDirs;
        createdDirs.reserve(entries.size() / 2 + 16);
        for (const auto& entry : entries) {
            if (entry.isDirectory) {
                if (createdDirs.insert(entry.targetPath).second) {
                    if (!mkdirs_p(entry.targetPath, errorOut)) {
                        ::close(inFd);
                        return RESULT_ERROR;
                    }
                    apply_mtime(entry.targetPath, dos_to_epoch(entry.dosTime, entry.dosDate));
                }
                if (entryDoneCb && completedEntries.find(entry.normName) == completedEntries.end()) {
                    entryDoneCb(entry.normName);
                }
            } else {
                const size_t slash = entry.targetPath.rfind('/');
                if (slash != std::string::npos) {
                    std::string parent = entry.targetPath.substr(0, slash);
                    if (!parent.empty() && createdDirs.insert(parent).second) {
                        if (!mkdirs_p(parent, errorOut)) {
                            ::close(inFd);
                            return RESULT_ERROR;
                        }
                    }
                }
            }
        }
    }

    for (size_t i = 0; i < entries.size(); ++i) {
        const auto& e = entries[i];
        if (e.isDirectory) continue;
        if (writeOutput && completedEntries.find(e.normName) != completedEntries.end()) {
            processedBytes.fetch_add(e.uncompressedSize, std::memory_order_relaxed);
            continue;
        }
        workIndices.push_back(i);
    }

    if (workIndices.empty()) {
        ::close(inFd);
        if (progressCb && !progressCb(nullptr, totalBytes, totalBytes)) {
            return RESULT_CANCELLED;
        }
        return RESULT_OK;
    }

    // Sort larger files first so worker threads finish balanced without tail-stragglers.
    std::sort(workIndices.begin(), workIndices.end(), [&](size_t a, size_t b) {
        return entries[a].uncompressedSize > entries[b].uncompressedSize;
    });

    const int numThreads = static_cast<int>(
        std::min<size_t>(static_cast<size_t>(clamped_threads()), workIndices.size())
    );
    std::atomic<size_t> nextWork{0};
    std::atomic<int> activeWorkers{numThreads};
    std::atomic<bool> cancelFlag{false};
    std::atomic<bool> hasError{false};

    std::mutex mu;
    std::string sharedError;
    std::string currentActiveName = entries[workIndices[0]].displayName;
    std::vector<std::string> pendingDone;

    std::vector<std::thread> workers;
    workers.reserve(numThreads);
    for (int t = 0; t < numThreads; ++t) {
        workers.emplace_back([&]() {
            libdeflate_decompressor* decomp = libdeflate_alloc_decompressor();
            if (!decomp) {
                std::lock_guard<std::mutex> lk(mu);
                if (sharedError.empty()) sharedError = "Failed to allocate libdeflate decompressor";
                hasError.store(true, std::memory_order_release);
                cancelFlag.store(true, std::memory_order_release);
                activeWorkers.fetch_sub(1, std::memory_order_release);
                return;
            }
            while (!cancelFlag.load(std::memory_order_relaxed)) {
                const size_t w = nextWork.fetch_add(1, std::memory_order_relaxed);
                if (w >= workIndices.size()) break;
                const auto& entry = entries[workIndices[w]];
                {
                    std::lock_guard<std::mutex> lk(mu);
                    currentActiveName = entry.displayName;
                }
                std::string localErr;
                if (!process_single_entry(
                        inFd, entry, writeOutput, decomp, processedBytes, cancelFlag, localErr)) {
                    if (!localErr.empty()) {
                        std::lock_guard<std::mutex> lk(mu);
                        if (sharedError.empty()) sharedError = localErr;
                        hasError.store(true, std::memory_order_release);
                    }
                    cancelFlag.store(true, std::memory_order_release);
                    break;
                }
                if (entryDoneCb) {
                    std::lock_guard<std::mutex> lk(mu);
                    pendingDone.push_back(entry.normName);
                }
            }
            libdeflate_free_decompressor(decomp);
            activeWorkers.fetch_sub(1, std::memory_order_release);
        });
    }

    // Calling-thread polling loop: invokes JNI-safe callbacks exclusively on caller thread.
    while (activeWorkers.load(std::memory_order_acquire) > 0) {
        std::this_thread::sleep_for(std::chrono::milliseconds(80));
        std::vector<std::string> drainedDone;
        std::string activeName;
        {
            std::lock_guard<std::mutex> lk(mu);
            drainedDone.swap(pendingDone);
            activeName = currentActiveName;
        }
        if (entryDoneCb) {
            for (const auto& path : drainedDone) {
                entryDoneCb(path);
            }
        }
        if (progressCb && !cancelFlag.load(std::memory_order_relaxed)) {
            const uint64_t doneBytes = std::min(processedBytes.load(std::memory_order_relaxed), totalBytes);
            if (!progressCb(activeName.c_str(), doneBytes, totalBytes)) {
                cancelFlag.store(true, std::memory_order_release);
            }
        }
    }

    for (auto& th : workers) {
        th.join();
    }
    ::close(inFd);

    if (entryDoneCb && !pendingDone.empty()) {
        for (const auto& path : pendingDone) {
            entryDoneCb(path);
        }
    }

    if (hasError.load(std::memory_order_acquire)) {
        errorOut = sharedError.empty() ? "Native ZIP operation failed" : sharedError;
        return RESULT_ERROR;
    }
    if (cancelFlag.load(std::memory_order_acquire)) {
        return RESULT_CANCELLED;
    }
    if (progressCb && !progressCb(nullptr, totalBytes, totalBytes)) {
        return RESULT_CANCELLED;
    }
    return RESULT_OK;
}

// -----------------------------------------------------------------------------
// Compression helpers
// -----------------------------------------------------------------------------

class BufferedFileWriter {
public:
    explicit BufferedFileWriter(int fd)
        : fd_(fd), buf_(WRITER_BUFFER_BYTES), pos_(0), flushed_(0) {}

    bool write(const void* data, size_t len, std::string& errOut) {
        const auto* p = static_cast<const uint8_t*>(data);
        size_t rem = len;
        while (rem > 0) {
            const size_t space = buf_.size() - pos_;
            const size_t chunk = std::min(rem, space);
            std::memcpy(buf_.data() + pos_, p, chunk);
            pos_ += chunk;
            p += chunk;
            rem -= chunk;
            if (pos_ == buf_.size()) {
                if (!flush(errOut)) return false;
            }
        }
        return true;
    }

    bool flush(std::string& errOut) {
        if (pos_ == 0) return true;
        if (!write_all(fd_, buf_.data(), pos_)) {
            errOut = errno_msg("Failed writing archive output");
            return false;
        }
        flushed_ += pos_;
        pos_ = 0;
        return true;
    }

    uint64_t bytesWritten() const { return flushed_ + pos_; }

private:
    int fd_;
    std::vector<uint8_t> buf_;
    size_t pos_;
    uint64_t flushed_;
};

struct CompressSourceItem {
    std::string fsPath;
    std::string zipPath;
    std::string displayName;
    uint64_t size = 0;
    time_t mtime = 0;
    bool isDirectory = false;
};

bool walk_source_item(
    const std::string& fsPath,
    const std::string& prefix,
    std::vector<CompressSourceItem>& outItems,
    uint64_t& totalBytes,
    std::string& errOut
) {
    struct stat st{};
    if (::lstat(fsPath.c_str(), &st) != 0) {
        errOut = errno_msg("Source not found: " + fsPath);
        return false;
    }
    if (S_ISLNK(st.st_mode)) {
        return true; // Skip symlinks safely without loops
    }
    const size_t slash = fsPath.rfind('/');
    const std::string baseName = (slash == std::string::npos) ? fsPath : fsPath.substr(slash + 1);
    const std::string entryName = prefix + baseName;

    if (S_ISDIR(st.st_mode)) {
        DIR* dir = ::opendir(fsPath.c_str());
        if (!dir) {
            errOut = errno_msg("Failed to open directory " + fsPath);
            return false;
        }
        std::vector<std::string> children;
        while (struct dirent* de = ::readdir(dir)) {
            if (std::strcmp(de->d_name, ".") == 0 || std::strcmp(de->d_name, "..") == 0) continue;
            children.emplace_back(de->d_name);
        }
        ::closedir(dir);

        if (children.empty()) {
            CompressSourceItem item;
            item.fsPath = fsPath;
            item.zipPath = entryName + "/";
            item.displayName = baseName;
            item.size = 0;
            item.mtime = st.st_mtime;
            item.isDirectory = true;
            outItems.push_back(std::move(item));
        } else {
            std::sort(children.begin(), children.end());
            for (const auto& child : children) {
                std::string childFs = (fsPath == "/") ? ("/" + child) : (fsPath + "/" + child);
                if (!walk_source_item(childFs, entryName + "/", outItems, totalBytes, errOut)) {
                    return false;
                }
            }
        }
    } else if (S_ISREG(st.st_mode)) {
        CompressSourceItem item;
        item.fsPath = fsPath;
        item.zipPath = entryName;
        item.displayName = baseName;
        item.size = st.st_size > 0 ? static_cast<uint64_t>(st.st_size) : 0;
        item.mtime = st.st_mtime;
        item.isDirectory = false;
        totalBytes += item.size;
        outItems.push_back(std::move(item));
    }
    return true;
}

struct WrittenZipRecord {
    std::string zipPath;
    uint16_t flags = 0;
    uint16_t method = 0;
    uint16_t dosTime = 0;
    uint16_t dosDate = 0;
    uint32_t crc32 = 0;
    uint64_t compSize = 0;
    uint64_t uncompSize = 0;
    uint64_t localOffset = 0;
    bool isDirectory = false;
};

int libdeflate_level_for(int levelIndex) {
    switch (levelIndex) {
        case 1: return 2;
        case 2: return 6;
        case 3: return 9;
        case 4: return 12;
        default: return 6;
    }
}

int zlib_level_for(int levelIndex) {
    switch (levelIndex) {
        case 1: return 1;
        case 2: return 5;
        case 3: return 7;
        case 4: return 9;
        default: return 5;
    }
}

bool write_local_header(
    BufferedFileWriter& writer,
    const std::string& zipPath,
    uint16_t flags,
    uint16_t method,
    uint16_t dosTime,
    uint16_t dosDate,
    uint32_t crc32,
    uint64_t compSize,
    uint64_t uncompSize,
    bool forceZip64Placeholder,
    std::string& errOut
) {
    const bool useZip64 = forceZip64Placeholder ||
                          compSize >= 0xFFFFFFFFull ||
                          uncompSize >= 0xFFFFFFFFull;
    const uint16_t versionNeeded = useZip64 ? 45u : 20u;
    const uint16_t extraLen = useZip64 ? 20u : 0u;

    uint8_t lh[30]{};
    write_le32(lh + 0, SIG_LOCAL_HEADER);
    write_le16(lh + 4, versionNeeded);
    write_le16(lh + 6, flags);
    write_le16(lh + 8, method);
    write_le16(lh + 10, dosTime);
    write_le16(lh + 12, dosDate);
    write_le32(lh + 14, crc32);
    write_le32(lh + 18, useZip64 ? 0xFFFFFFFFu : static_cast<uint32_t>(compSize));
    write_le32(lh + 22, useZip64 ? 0xFFFFFFFFu : static_cast<uint32_t>(uncompSize));
    write_le16(lh + 26, static_cast<uint16_t>(zipPath.size()));
    write_le16(lh + 28, extraLen);

    if (!writer.write(lh, sizeof(lh), errOut)) return false;
    if (!zipPath.empty() && !writer.write(zipPath.data(), zipPath.size(), errOut)) return false;
    if (useZip64) {
        uint8_t ext[20]{};
        write_le16(ext + 0, 0x0001u);
        write_le16(ext + 2, 16u);
        write_le64(ext + 4, forceZip64Placeholder ? 0ull : uncompSize);
        write_le64(ext + 12, forceZip64Placeholder ? 0ull : compSize);
        if (!writer.write(ext, sizeof(ext), errOut)) return false;
    }
    return true;
}

bool write_data_descriptor(
    BufferedFileWriter& writer,
    uint32_t crc32,
    uint64_t compSize,
    uint64_t uncompSize,
    bool zip64,
    std::string& errOut
) {
    if (zip64) {
        uint8_t dd[24]{};
        write_le32(dd + 0, SIG_DATA_DESC);
        write_le32(dd + 4, crc32);
        write_le64(dd + 8, compSize);
        write_le64(dd + 16, uncompSize);
        return writer.write(dd, sizeof(dd), errOut);
    } else {
        uint8_t dd[16]{};
        write_le32(dd + 0, SIG_DATA_DESC);
        write_le32(dd + 4, crc32);
        write_le32(dd + 8, static_cast<uint32_t>(compSize));
        write_le32(dd + 12, static_cast<uint32_t>(uncompSize));
        return writer.write(dd, sizeof(dd), errOut);
    }
}

bool compress_huge_file_parallel(
    const CompressSourceItem& item,
    int levelIndex,
    BufferedFileWriter& writer,
    WrittenZipRecord& recOut,
    std::atomic<uint64_t>& processedBytes,
    std::atomic<bool>& cancelFlag,
    const ProgressFn& progressCb,
    uint64_t totalBytes,
    std::string& errOut
) {
    const int inFd = ::open(item.fsPath.c_str(), O_RDONLY);
    if (inFd < 0) {
        errOut = errno_msg("Failed to open " + item.fsPath);
        return false;
    }

    uint16_t dosTime = 0, dosDate = 0;
    epoch_to_dos(item.mtime, dosTime, dosDate);

    const bool useStore = (levelIndex == 0);
    const bool useZip64Desc = (item.size >= 0xFFFFFFFFull);
    const uint16_t method = useStore ? 0u : 8u;
    const uint16_t flags = 0x0800u | 0x0008u; // UTF-8 + Data Descriptor

    recOut.zipPath = item.zipPath;
    recOut.flags = flags;
    recOut.method = method;
    recOut.dosTime = dosTime;
    recOut.dosDate = dosDate;
    recOut.localOffset = writer.bytesWritten();
    recOut.uncompSize = item.size;
    recOut.isDirectory = false;

    if (!write_local_header(
            writer, item.zipPath, flags, method, dosTime, dosDate, 0u, 0ull, 0ull, useZip64Desc, errOut)) {
        ::close(inFd);
        return false;
    }

    auto lastEmit = std::chrono::steady_clock::now();
    auto maybeEmit = [&](bool force) -> bool {
        if (!progressCb) return true;
        auto now = std::chrono::steady_clock::now();
        if (!force &&
            std::chrono::duration_cast<std::chrono::milliseconds>(now - lastEmit).count() < 80) {
            return true;
        }
        lastEmit = now;
        const uint64_t done = std::min(processedBytes.load(std::memory_order_relaxed), totalBytes);
        if (!progressCb(item.displayName.c_str(), done, totalBytes)) {
            cancelFlag.store(true, std::memory_order_release);
            return false;
        }
        return true;
    };

    uint32_t totalCrc = 0;
    uint64_t totalComp = 0;

    if (useStore) {
        std::vector<uint8_t> buf(COMPRESS_BLOCK_BYTES);
        uint64_t off = 0;
        while (off < item.size) {
            if (cancelFlag.load(std::memory_order_relaxed)) {
                ::close(inFd);
                return false;
            }
            const size_t n = static_cast<size_t>(std::min<uint64_t>(buf.size(), item.size - off));
            if (!pread_all(inFd, buf.data(), n, off)) {
                ::close(inFd);
                errOut = errno_msg("Failed reading " + item.fsPath);
                return false;
            }
            totalCrc = libdeflate_crc32(totalCrc, buf.data(), n);
            if (!writer.write(buf.data(), n, errOut)) {
                ::close(inFd);
                return false;
            }
            off += n;
            totalComp += n;
            processedBytes.fetch_add(n, std::memory_order_relaxed);
            if (!maybeEmit(false)) {
                ::close(inFd);
                return false;
            }
        }
    } else {
        // Multi-core parallel raw deflate blocks (pigz-style) + crc32_combine
        const uint64_t numBlocks = (item.size + COMPRESS_BLOCK_BYTES - 1) / COMPRESS_BLOCK_BYTES;
        const int numThreads = static_cast<int>(
            std::min<uint64_t>(static_cast<uint64_t>(clamped_threads()), numBlocks)
        );
        const int zLevel = zlib_level_for(levelIndex);

        struct BlockResult {
            std::vector<uint8_t> comp;
            uint64_t rawLen = 0;
            uint32_t crc = 0;
            bool ok = false;
        };

        const uint64_t windowSize = static_cast<uint64_t>(numThreads) * 2ull;
        std::vector<BlockResult> slots(windowSize);
        std::mutex mu;
        std::condition_variable cv;
        uint64_t nextProduce = 0;
        uint64_t nextWrite = 0;
        std::vector<bool> ready(windowSize, false);
        std::string sharedErr;

        std::vector<std::thread> workers;
        workers.reserve(numThreads);
        for (int t = 0; t < numThreads; ++t) {
            workers.emplace_back([&]() {
                std::vector<uint8_t> rawBuf(COMPRESS_BLOCK_BYTES);
                while (!cancelFlag.load(std::memory_order_relaxed)) {
                    uint64_t bIdx = 0;
                    {
                        std::unique_lock<std::mutex> lk(mu);
                        cv.wait(lk, [&]() {
                            return cancelFlag.load(std::memory_order_relaxed) ||
                                   nextProduce >= numBlocks ||
                                   (nextProduce - nextWrite) < windowSize;
                        });
                        if (cancelFlag.load(std::memory_order_relaxed) || nextProduce >= numBlocks) break;
                        bIdx = nextProduce++;
                    }
                    const uint64_t offset = bIdx * COMPRESS_BLOCK_BYTES;
                    const size_t rawLen = static_cast<size_t>(
                        std::min<uint64_t>(COMPRESS_BLOCK_BYTES, item.size - offset)
                    );
                    if (!pread_all(inFd, rawBuf.data(), rawLen, offset)) {
                        std::lock_guard<std::mutex> lk(mu);
                        if (sharedErr.empty()) sharedErr = errno_msg("Failed reading " + item.fsPath);
                        cancelFlag.store(true, std::memory_order_release);
                        cv.notify_all();
                        break;
                    }
                    const uint32_t blockCrc = libdeflate_crc32(0, rawBuf.data(), rawLen);
                    const bool isFinal = (bIdx + 1 == numBlocks);
                    std::vector<uint8_t> compBytes;
                    if (!deflate_raw_block(rawBuf.data(), rawLen, zLevel, isFinal, compBytes)) {
                        std::lock_guard<std::mutex> lk(mu);
                        if (sharedErr.empty()) sharedErr = "Parallel deflate failed for " + item.fsPath;
                        cancelFlag.store(true, std::memory_order_release);
                        cv.notify_all();
                        break;
                    }
                    {
                        std::lock_guard<std::mutex> lk(mu);
                        const size_t slot = static_cast<size_t>(bIdx % windowSize);
                        slots[slot].comp = std::move(compBytes);
                        slots[slot].rawLen = rawLen;
                        slots[slot].crc = blockCrc;
                        slots[slot].ok = true;
                        ready[slot] = true;
                    }
                    cv.notify_all();
                }
            });
        }

        while (nextWrite < numBlocks && !cancelFlag.load(std::memory_order_relaxed)) {
            BlockResult res;
            {
                std::unique_lock<std::mutex> lk(mu);
                cv.wait(lk, [&]() {
                    return cancelFlag.load(std::memory_order_relaxed) ||
                           ready[static_cast<size_t>(nextWrite % windowSize)];
                });
                if (cancelFlag.load(std::memory_order_relaxed)) break;
                const size_t slot = static_cast<size_t>(nextWrite % windowSize);
                res = std::move(slots[slot]);
                slots[slot] = BlockResult{};
                ready[slot] = false;
            }
            cv.notify_all();

            if (!res.ok) break;
            if (!res.comp.empty() && !writer.write(res.comp.data(), res.comp.size(), errOut)) {
                cancelFlag.store(true, std::memory_order_release);
                cv.notify_all();
                break;
            }
            totalCrc = (nextWrite == 0)
                ? res.crc
                : crc32_combine_hw(totalCrc, res.crc, res.rawLen);
            totalComp += res.comp.size();
            processedBytes.fetch_add(res.rawLen, std::memory_order_relaxed);
            ++nextWrite;
            if (!maybeEmit(false)) {
                cv.notify_all();
                break;
            }
        }

        for (auto& th : workers) {
            th.join();
        }
        if (!sharedErr.empty()) {
            errOut = sharedErr;
            ::close(inFd);
            return false;
        }
        if (cancelFlag.load(std::memory_order_relaxed)) {
            ::close(inFd);
            return false;
        }
    }

    ::close(inFd);
    recOut.crc32 = totalCrc;
    recOut.compSize = totalComp;
    if (!write_data_descriptor(writer, totalCrc, totalComp, item.size, useZip64Desc, errOut)) {
        return false;
    }
    maybeEmit(true);
    return true;
}

} // namespace

// -----------------------------------------------------------------------------
// Public API
// -----------------------------------------------------------------------------

std::string hardware_summary() {
    std::ostringstream ss;
#if defined(__aarch64__)
    unsigned long hwcap = ::getauxval(AT_HWCAP);
    ss << "ARM64 NEON";
    if (hwcap & (1UL << 7)) ss << " + CRC32";
    if (hwcap & (1UL << 4)) ss << " + PMULL";
#elif defined(__arm__)
    unsigned long hwcap = ::getauxval(AT_HWCAP);
    ss << ((hwcap & (1UL << 12)) ? "ARMv7 NEON" : "ARMv7");
#elif defined(__x86_64__)
    ss << "x86_64 SIMD";
#else
    ss << "Native";
#endif
    ss << " · " << clamped_threads() << " threads";
    return ss.str();
}

uint32_t crc32_hw(uint32_t prevCrc, const uint8_t* data, size_t len) {
    return libdeflate_crc32(prevCrc, data, len);
}

uint32_t crc32_combine_hw(uint32_t crc1, uint32_t crc2, uint64_t len2) {
    uLong combined = ::crc32_combine(
        static_cast<uLong>(crc1),
        static_cast<uLong>(crc2),
        static_cast<z_off_t>(len2)
    );
    return static_cast<uint32_t>(combined);
}

bool deflate_raw_block(
    const uint8_t* input,
    size_t len,
    int level,
    bool isFinal,
    std::vector<uint8_t>& outBytes
) {
    z_stream zs{};
    if (::deflateInit2(
            &zs,
            std::clamp(level, 1, 9),
            Z_DEFLATED,
            -MAX_WBITS,
            8,
            Z_DEFAULT_STRATEGY) != Z_OK) {
        return false;
    }
    const uLong bound = ::deflateBound(&zs, static_cast<uLong>(len)) + 16u;
    outBytes.resize(bound);
    zs.next_in = const_cast<Bytef*>(reinterpret_cast<const Bytef*>(input));
    zs.avail_in = static_cast<uInt>(len);
    zs.next_out = reinterpret_cast<Bytef*>(outBytes.data());
    zs.avail_out = static_cast<uInt>(outBytes.size());

    const int flush = isFinal ? Z_FINISH : Z_SYNC_FLUSH;
    const int ret = ::deflate(&zs, flush);
    if (isFinal ? (ret != Z_STREAM_END) : (ret != Z_OK)) {
        ::deflateEnd(&zs);
        return false;
    }
    outBytes.resize(zs.total_out);
    ::deflateEnd(&zs);
    return true;
}

int extract_zip_parallel(
    const std::string& archivePath,
    const std::string& destDir,
    const std::unordered_set<std::string>& completedEntries,
    const ProgressFn& progressCb,
    const EntryDoneFn& entryDoneCb,
    std::string& errorOut
) {
    return run_parallel_read_op(
        archivePath, destDir, true, completedEntries, progressCb, entryDoneCb, errorOut
    );
}

int verify_zip_parallel(
    const std::string& archivePath,
    const ProgressFn& progressCb,
    std::string& errorOut
) {
    static const std::unordered_set<std::string> emptyDone;
    return run_parallel_read_op(
        archivePath, "", false, emptyDone, progressCb, EntryDoneFn{}, errorOut
    );
}

int compress_zip_parallel(
    const std::vector<std::string>& sourcePaths,
    const std::string& outputPath,
    int levelIndex,
    const ProgressFn& progressCb,
    std::string& errorOut
) {
    if (sourcePaths.empty()) {
        errorOut = "No source paths provided";
        return RESULT_ERROR;
    }

    std::vector<CompressSourceItem> items;
    uint64_t totalBytes = 0;
    for (const auto& src : sourcePaths) {
        std::string clean = src;
        while (clean.size() > 1 && clean.back() == '/') clean.pop_back();
        if (!walk_source_item(clean, "", items, totalBytes, errorOut)) {
            return RESULT_ERROR;
        }
    }

    const size_t outSlash = outputPath.rfind('/');
    if (outSlash != std::string::npos) {
        std::string parent = outputPath.substr(0, outSlash);
        if (!parent.empty() && !mkdirs_p(parent, errorOut)) {
            return RESULT_ERROR;
        }
    }

    const int outFd = ::open(outputPath.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (outFd < 0) {
        errorOut = errno_msg("Failed to create output archive " + outputPath);
        return RESULT_ERROR;
    }

    BufferedFileWriter writer(outFd);
    std::vector<WrittenZipRecord> records;
    records.reserve(items.size());

    std::atomic<uint64_t> processedBytes{0};
    std::atomic<bool> cancelFlag{false};

    auto failAndDelete = [&](int code) -> int {
        ::close(outFd);
        ::unlink(outputPath.c_str());
        return code;
    };

    const bool useStore = (levelIndex == 0);
    const int libdefLevel = libdeflate_level_for(levelIndex);
    const int numThreads = clamped_threads();

    struct PreparedSmallEntry {
        size_t itemIdx = 0;
        std::vector<uint8_t> payload;
        uint32_t crc32 = 0;
        uint16_t method = 0;
        uint64_t uncompSize = 0;
        bool ready = false;
        bool ok = false;
    };

    auto flushSmallRun = [&](size_t runStart, size_t runEnd) -> int {
        const size_t count = runEnd - runStart;
        if (count == 0) return RESULT_OK;

        const size_t window = std::min<size_t>(count, static_cast<size_t>(numThreads) * 2u);
        const int workersCount = static_cast<int>(std::min<size_t>(static_cast<size_t>(numThreads), count));
        std::vector<PreparedSmallEntry> slots(window);
        std::mutex mu;
        std::condition_variable cv;
        size_t nextProduce = 0;
        size_t nextWrite = 0;
        std::string sharedErr;

        std::vector<std::thread> workers;
        workers.reserve(workersCount);
        for (int t = 0; t < workersCount; ++t) {
            workers.emplace_back([&]() {
                libdeflate_compressor* comp = useStore ? nullptr : libdeflate_alloc_compressor(libdefLevel);
                if (!useStore && !comp) {
                    std::lock_guard<std::mutex> lk(mu);
                    if (sharedErr.empty()) sharedErr = "Failed to allocate libdeflate compressor";
                    cancelFlag.store(true, std::memory_order_release);
                    cv.notify_all();
                    return;
                }
                while (!cancelFlag.load(std::memory_order_relaxed)) {
                    size_t localIdx = 0;
                    {
                        std::unique_lock<std::mutex> lk(mu);
                        cv.wait(lk, [&]() {
                            return cancelFlag.load(std::memory_order_relaxed) ||
                                   nextProduce >= count ||
                                   (nextProduce - nextWrite) < window;
                        });
                        if (cancelFlag.load(std::memory_order_relaxed) || nextProduce >= count) break;
                        localIdx = nextProduce++;
                    }
                    const auto& item = items[runStart + localIdx];
                    PreparedSmallEntry prep;
                    prep.itemIdx = runStart + localIdx;
                    prep.uncompSize = item.size;

                    if (item.size > 0) {
                        std::vector<uint8_t> raw(item.size);
                        const int fd = ::open(item.fsPath.c_str(), O_RDONLY);
                        if (fd < 0 || !pread_all(fd, raw.data(), raw.size(), 0)) {
                            if (fd >= 0) ::close(fd);
                            std::lock_guard<std::mutex> lk(mu);
                            if (sharedErr.empty()) sharedErr = errno_msg("Failed reading " + item.fsPath);
                            cancelFlag.store(true, std::memory_order_release);
                            cv.notify_all();
                            break;
                        }
                        ::close(fd);
                        prep.crc32 = libdeflate_crc32(0, raw.data(), raw.size());
                        if (useStore) {
                            prep.method = 0;
                            prep.payload = std::move(raw);
                        } else {
                            const size_t bound = libdeflate_deflate_compress_bound(comp, raw.size());
                            std::vector<uint8_t> compBuf(bound);
                            const size_t compSize = libdeflate_deflate_compress(
                                comp, raw.data(), raw.size(), compBuf.data(), compBuf.size()
                            );
                            if (compSize > 0 && compSize < raw.size()) {
                                compBuf.resize(compSize);
                                prep.method = 8;
                                prep.payload = std::move(compBuf);
                            } else {
                                prep.method = 0;
                                prep.payload = std::move(raw);
                            }
                        }
                    } else {
                        prep.method = 0;
                        prep.crc32 = 0;
                    }
                    prep.ok = true;
                    prep.ready = true;
                    {
                        std::lock_guard<std::mutex> lk(mu);
                        slots[localIdx % window] = std::move(prep);
                    }
                    cv.notify_all();
                }
                if (comp) libdeflate_free_compressor(comp);
            });
        }

        auto lastEmit = std::chrono::steady_clock::now();
        while (nextWrite < count && !cancelFlag.load(std::memory_order_relaxed)) {
            PreparedSmallEntry prep;
            {
                std::unique_lock<std::mutex> lk(mu);
                cv.wait(lk, [&]() {
                    return cancelFlag.load(std::memory_order_relaxed) ||
                           slots[nextWrite % window].ready;
                });
                if (cancelFlag.load(std::memory_order_relaxed)) break;
                prep = std::move(slots[nextWrite % window]);
                slots[nextWrite % window] = PreparedSmallEntry{};
            }
            cv.notify_all();

            if (!prep.ok) break;
            const auto& item = items[prep.itemIdx];
            uint16_t dosTime = 0, dosDate = 0;
            epoch_to_dos(item.mtime, dosTime, dosDate);

            WrittenZipRecord rec;
            rec.zipPath = item.zipPath;
            rec.flags = 0x0800u; // UTF-8
            rec.method = prep.method;
            rec.dosTime = dosTime;
            rec.dosDate = dosDate;
            rec.crc32 = prep.crc32;
            rec.compSize = prep.payload.size();
            rec.uncompSize = prep.uncompSize;
            rec.localOffset = writer.bytesWritten();
            rec.isDirectory = false;

            if (!write_local_header(
                    writer, rec.zipPath, rec.flags, rec.method,
                    rec.dosTime, rec.dosDate, rec.crc32,
                    rec.compSize, rec.uncompSize, false, errorOut)) {
                cancelFlag.store(true, std::memory_order_release);
                cv.notify_all();
                break;
            }
            if (!prep.payload.empty() &&
                !writer.write(prep.payload.data(), prep.payload.size(), errorOut)) {
                cancelFlag.store(true, std::memory_order_release);
                cv.notify_all();
                break;
            }
            records.push_back(std::move(rec));
            processedBytes.fetch_add(prep.uncompSize, std::memory_order_relaxed);
            ++nextWrite;

            if (progressCb) {
                auto now = std::chrono::steady_clock::now();
                if (nextWrite == count ||
                    std::chrono::duration_cast<std::chrono::milliseconds>(now - lastEmit).count() >= 80) {
                    lastEmit = now;
                    const uint64_t done = std::min(processedBytes.load(std::memory_order_relaxed), totalBytes);
                    if (!progressCb(item.displayName.c_str(), done, totalBytes)) {
                        cancelFlag.store(true, std::memory_order_release);
                        cv.notify_all();
                        break;
                    }
                }
            }
        }

        for (auto& th : workers) {
            th.join();
        }
        if (!sharedErr.empty()) {
            errorOut = sharedErr;
            return RESULT_ERROR;
        }
        if (!errorOut.empty()) return RESULT_ERROR;
        if (cancelFlag.load(std::memory_order_acquire)) return RESULT_CANCELLED;
        return RESULT_OK;
    };

    size_t i = 0;
    while (i < items.size()) {
        if (cancelFlag.load(std::memory_order_relaxed)) {
            return failAndDelete(RESULT_CANCELLED);
        }
        const auto& item = items[i];
        if (item.isDirectory) {
            uint16_t dosTime = 0, dosDate = 0;
            epoch_to_dos(item.mtime, dosTime, dosDate);
            WrittenZipRecord rec;
            rec.zipPath = item.zipPath;
            rec.flags = 0x0800u;
            rec.method = 0;
            rec.dosTime = dosTime;
            rec.dosDate = dosDate;
            rec.localOffset = writer.bytesWritten();
            rec.isDirectory = true;
            if (!write_local_header(
                    writer, rec.zipPath, rec.flags, rec.method,
                    rec.dosTime, rec.dosDate, 0u, 0ull, 0ull, false, errorOut)) {
                return failAndDelete(RESULT_ERROR);
            }
            records.push_back(std::move(rec));
            ++i;
        } else if (item.size > COMPRESS_ONE_SHOT_LIMIT) {
            WrittenZipRecord rec;
            if (!compress_huge_file_parallel(
                    item, levelIndex, writer, rec, processedBytes, cancelFlag,
                    progressCb, totalBytes, errorOut)) {
                return failAndDelete(cancelFlag.load() ? RESULT_CANCELLED : RESULT_ERROR);
            }
            records.push_back(std::move(rec));
            ++i;
        } else {
            size_t runEnd = i;
            while (runEnd < items.size() &&
                   !items[runEnd].isDirectory &&
                   items[runEnd].size <= COMPRESS_ONE_SHOT_LIMIT) {
                ++runEnd;
            }
            const int runRes = flushSmallRun(i, runEnd);
            if (runRes != RESULT_OK) {
                return failAndDelete(runRes);
            }
            i = runEnd;
        }
    }

    // Write Central Directory + optional ZIP64 EOCD + EOCD once at the end.
    const uint64_t cdOffset = writer.bytesWritten();
    for (const auto& rec : records) {
        const bool needZ64Size = rec.compSize >= 0xFFFFFFFFull || rec.uncompSize >= 0xFFFFFFFFull;
        const bool needZ64Off  = rec.localOffset >= 0xFFFFFFFFull;
        const uint16_t z64DataLen = (needZ64Size ? 16u : 0u) + (needZ64Off ? 8u : 0u);
        const uint16_t extraLen = (z64DataLen > 0) ? (4u + z64DataLen) : 0u;

        uint8_t cd[46]{};
        write_le32(cd + 0, SIG_CD_HEADER);
        write_le16(cd + 4, (3u << 8) | 45u); // Unix creator, version 4.5
        write_le16(cd + 6, (needZ64Size || needZ64Off) ? 45u : 20u);
        write_le16(cd + 8, rec.flags);
        write_le16(cd + 10, rec.method);
        write_le16(cd + 12, rec.dosTime);
        write_le16(cd + 14, rec.dosDate);
        write_le32(cd + 16, rec.crc32);
        write_le32(cd + 20, needZ64Size ? 0xFFFFFFFFu : static_cast<uint32_t>(rec.compSize));
        write_le32(cd + 24, needZ64Size ? 0xFFFFFFFFu : static_cast<uint32_t>(rec.uncompSize));
        write_le16(cd + 28, static_cast<uint16_t>(rec.zipPath.size()));
        write_le16(cd + 30, extraLen);
        write_le16(cd + 32, 0u);
        write_le16(cd + 34, 0u);
        write_le16(cd + 36, 0u);
        write_le32(cd + 38, rec.isDirectory ? (0x41ED0000u | 0x10u) : 0x81A40000u);
        write_le32(cd + 42, needZ64Off ? 0xFFFFFFFFu : static_cast<uint32_t>(rec.localOffset));

        if (!writer.write(cd, sizeof(cd), errorOut)) return failAndDelete(RESULT_ERROR);
        if (!rec.zipPath.empty() && !writer.write(rec.zipPath.data(), rec.zipPath.size(), errorOut)) {
            return failAndDelete(RESULT_ERROR);
        }
        if (extraLen > 0) {
            uint8_t zext[28]{};
            write_le16(zext + 0, 0x0001u);
            write_le16(zext + 2, z64DataLen);
            size_t zp = 4;
            if (needZ64Size) {
                write_le64(zext + zp, rec.uncompSize); zp += 8;
                write_le64(zext + zp, rec.compSize);   zp += 8;
            }
            if (needZ64Off) {
                write_le64(zext + zp, rec.localOffset); zp += 8;
            }
            if (!writer.write(zext, zp, errorOut)) return failAndDelete(RESULT_ERROR);
        }
    }

    const uint64_t cdSize = writer.bytesWritten() - cdOffset;
    const uint64_t entryCount = records.size();
    const bool needZ64Eocd = entryCount >= 0xFFFFull || cdSize >= 0xFFFFFFFFull || cdOffset >= 0xFFFFFFFFull;

    if (needZ64Eocd) {
        const uint64_t z64Offset = writer.bytesWritten();
        uint8_t z64[56]{};
        write_le32(z64 + 0, SIG_ZIP64_EOCD);
        write_le64(z64 + 4, 44ull);
        write_le16(z64 + 12, (3u << 8) | 45u);
        write_le16(z64 + 14, 45u);
        write_le32(z64 + 16, 0u);
        write_le32(z64 + 20, 0u);
        write_le64(z64 + 24, entryCount);
        write_le64(z64 + 32, entryCount);
        write_le64(z64 + 40, cdSize);
        write_le64(z64 + 48, cdOffset);
        if (!writer.write(z64, sizeof(z64), errorOut)) return failAndDelete(RESULT_ERROR);

        uint8_t loc[20]{};
        write_le32(loc + 0, SIG_ZIP64_LOC);
        write_le32(loc + 4, 0u);
        write_le64(loc + 8, z64Offset);
        write_le32(loc + 16, 1u);
        if (!writer.write(loc, sizeof(loc), errorOut)) return failAndDelete(RESULT_ERROR);
    }

    uint8_t eocd[22]{};
    write_le32(eocd + 0, SIG_EOCD);
    write_le16(eocd + 4, 0u);
    write_le16(eocd + 6, 0u);
    write_le16(eocd + 8, entryCount >= 0xFFFFull ? 0xFFFFu : static_cast<uint16_t>(entryCount));
    write_le16(eocd + 10, entryCount >= 0xFFFFull ? 0xFFFFu : static_cast<uint16_t>(entryCount));
    write_le32(eocd + 12, cdSize >= 0xFFFFFFFFull ? 0xFFFFFFFFu : static_cast<uint32_t>(cdSize));
    write_le32(eocd + 16, cdOffset >= 0xFFFFFFFFull ? 0xFFFFFFFFu : static_cast<uint32_t>(cdOffset));
    write_le16(eocd + 20, 0u);
    if (!writer.write(eocd, sizeof(eocd), errorOut)) return failAndDelete(RESULT_ERROR);

    if (!writer.flush(errorOut)) return failAndDelete(RESULT_ERROR);
    ::close(outFd);

    if (progressCb && !progressCb(nullptr, totalBytes, totalBytes)) {
        ::unlink(outputPath.c_str());
        return RESULT_CANCELLED;
    }
    return RESULT_OK;
}

} // namespace lf_archive
