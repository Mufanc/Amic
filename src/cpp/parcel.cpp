#include "parcel.h"

#include <binder/Parcel.h>
#include <linux/android/binder.h>
#include <utils/StrongPointer.h>

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <new>
#include <stdexcept>
#include <string>
#include <unistd.h>

#include "amic/src/parcel.rs.h"

using android::Parcel;
using android::sp;

namespace amic::parcel {

static_assert(sizeof(flat_binder_object) == 24);

static Parcel &borrow_parcel(std::size_t address) {
    auto *parcel = reinterpret_cast<Parcel *>(address);

    if (parcel == nullptr) {
        throw std::runtime_error("Parcel pointer is null");
    }

    return *parcel;
}

static std::size_t probe_objects_count_offset(const std::uint8_t *source, std::size_t length) {
    auto *copy = static_cast<std::uint8_t *>(std::calloc(1, length));

    if (copy == nullptr) {
        throw std::bad_alloc();
    }

    std::memcpy(copy, source, length);

    const auto *parcel = reinterpret_cast<const Parcel *>(copy);
    constexpr std::size_t marker = 1;
    std::size_t count_offset = length;

    for (std::size_t offset = 0; offset < length; offset += sizeof(marker)) {
        std::memcpy(copy + offset, &marker, sizeof(marker));

        // The copy is only used to call the read-only getter.
        const std::size_t count = parcel->objectsCount();

        std::memcpy(copy + offset, source + offset, sizeof(marker));

        if (count == marker) {
            count_offset = offset;
            break;
        }
    }

    std::free(copy);

    if (count_offset == length) {
        throw std::runtime_error("could not locate the Parcel object count");
    }

    return count_offset;
}

static void verify_object_table(Parcel &parcel, const std::uint8_t *source, std::size_t count_offset,
                         std::size_t table_offset) {
    const int blackhole = ::open("/dev/null", O_RDONLY | O_CLOEXEC);

    if (blackhole < 0) {
        throw std::runtime_error("could not open /dev/null");
    }

    binder_size_t expected[2];

    for (auto &offset : expected) {
        offset = parcel.dataPosition();

        const std::int32_t status = parcel.writeDupFileDescriptor(blackhole);

        if (status != 0) {
            ::close(blackhole);

            throw std::runtime_error("the Parcel rejected the test file descriptor");
        }
    }

    ::close(blackhole);

    std::size_t count;
    const binder_size_t *table;

    std::memcpy(&count, source + count_offset, sizeof(count));
    std::memcpy(&table, source + table_offset, sizeof(table));

    if (count != 2 || parcel.objectsCount() != count || table == nullptr) {
        throw std::runtime_error("the Parcel object table failed validation");
    }

    binder_size_t offsets[2];

    std::memcpy(offsets, table, sizeof(offsets));

    if (offsets[0] != expected[0] || offsets[1] != expected[1]) {
        throw std::runtime_error("the Parcel object offsets failed validation");
    }
}

struct ScopedParcel final {
    explicit ScopedParcel(std::size_t length)
        : memory{static_cast<std::uint8_t *>(std::calloc(1, length))} {
        if (memory == nullptr) {
            throw std::bad_alloc();
        }

        new (memory) Parcel;
    }

    ~ScopedParcel() {
        reinterpret_cast<Parcel *>(memory)->~Parcel();
        std::free(memory);
    }

    ScopedParcel(const ScopedParcel &) = delete;
    ScopedParcel &operator=(const ScopedParcel &) = delete;

    Parcel &parcel() { return *reinterpret_cast<Parcel *>(memory); }
    const std::uint8_t *bytes() const { return memory; }

    std::uint8_t *memory;
};

struct ParcelPositionGuard final {
    explicit ParcelPositionGuard(Parcel &parcel)
        : parcel{parcel}, position{parcel.dataPosition()} {}

    ~ParcelPositionGuard() { parcel.setDataPosition(position); }

    ParcelPositionGuard(const ParcelPositionGuard &) = delete;
    ParcelPositionGuard &operator=(const ParcelPositionGuard &) = delete;

    Parcel &parcel;
    std::size_t position;
};

struct OwnedFd final {
    explicit OwnedFd(int value = -1) : value{value} {}

    ~OwnedFd() {
        if (value >= 0) {
            ::close(value);
        }
    }

    OwnedFd(const OwnedFd &) = delete;
    OwnedFd &operator=(const OwnedFd &) = delete;

    OwnedFd &operator=(OwnedFd &&other) noexcept {
        if (this != &other) {
            if (value >= 0) {
                ::close(value);
            }

            value = other.value;
            other.value = -1;
        }

        return *this;
    }

    int value;
};

struct Layout final {
    std::size_t objects;
    std::size_t count;
};

static Layout probe_layout() {
    const long page_size = sysconf(_SC_PAGESIZE);

    if (page_size <= 0) {
        throw std::runtime_error("could not determine the system page size");
    }

    const auto length = static_cast<std::size_t>(page_size);
    ScopedParcel page{length};
    const std::uint8_t *source = page.bytes();
    const std::size_t count_offset = probe_objects_count_offset(source, length);

    if (count_offset < sizeof(void *)) {
        throw std::runtime_error("invalid Parcel object count offset");
    }

    const std::size_t table_offset = count_offset - sizeof(void *);

    verify_object_table(page.parcel(), source, count_offset, table_offset);

    return Layout{table_offset, count_offset};
}

static const Layout &cached_layout() {
    static const Layout layout = probe_layout();

    return layout;
}

ParcelInfo parcel_info(std::size_t address) {
    Parcel &parcel = borrow_parcel(address);

    if (parcel.isForRpc()) {
        throw std::runtime_error("the Parcel is for RPC");
    }

    const std::size_t position = parcel.dataPosition();

    parcel.setDataPosition(0);

    const std::size_t data_size = parcel.dataSize();

    parcel.setDataPosition(position);

    ParcelInfo info;

    info.data_size = data_size;
    info.object_count = parcel.objectsCount();

    return info;
}

void copy_parcel_data(std::size_t address, rust::Slice<std::uint8_t> data,
                      rust::Slice<std::uint32_t> offsets) {
    Parcel &parcel = borrow_parcel(address);

    if (parcel.isForRpc()) {
        throw std::runtime_error("the Parcel is for RPC");
    }

    const ParcelPositionGuard guard{parcel};

    parcel.setDataPosition(0);

    const std::size_t data_size = parcel.dataSize();
    const std::size_t object_count = parcel.objectsCount();

    if (data.size() != data_size) {
        throw std::runtime_error("the Parcel data size changed");
    }

    if (offsets.size() != object_count) {
        throw std::runtime_error("the Parcel object count changed");
    }

    if (data_size != 0) {
        const std::uint8_t *source = parcel.data();

        if (source == nullptr) {
            throw std::runtime_error("the Parcel has no data buffer");
        }

        std::memcpy(data.data(), source, data_size);
    }

    const binder_size_t *table = nullptr;

    if (object_count != 0) {
        const Layout &layout = cached_layout();
        const auto *raw = reinterpret_cast<const std::uint8_t *>(&parcel);

        std::memcpy(&table, raw + layout.objects, sizeof(table));

        if (table == nullptr) {
            throw std::runtime_error("the Parcel object table is null");
        }
    }

    for (std::size_t index = 0; index < object_count; ++index) {
        const binder_size_t offset = table[index];

        if (offset > UINT32_MAX) {
            throw std::overflow_error("Parcel object offset is too large");
        }

        offsets[index] = static_cast<std::uint32_t>(offset);
    }

    std::sort(offsets.begin(), offsets.end());
}

void restore_parcel_data(std::size_t address, rust::Slice<const std::uint8_t> data,
                         rust::Slice<const std::uint32_t> offsets) {
    Parcel &parcel = borrow_parcel(address);

    if (parcel.isForRpc()) {
        throw std::runtime_error("the Parcel is for RPC");
    }

    if (parcel.dataSize() != 0 || parcel.objectsCount() != 0) {
        throw std::runtime_error("the destination Parcel is not empty");
    }

    const std::int32_t status = parcel.setData(data.data(), data.size());

    if (status != 0) {
        throw std::runtime_error(std::string{"could not install the Parcel data: "} + std::to_string(status));
    }

    OwnedFd blackhole;
    std::size_t previous_end = 0;

    for (const std::uint32_t raw : offsets) {
        const std::size_t offset = raw;

        if (offset % sizeof(std::uint32_t) != 0) {
            throw std::runtime_error("Parcel object at unaligned offset " + std::to_string(offset));
        }

        if (offset < previous_end) {
            throw std::runtime_error("Parcel objects overlap or are out of order");
        }

        if (offset > data.size() || sizeof(flat_binder_object) > data.size() - offset) {
            throw std::runtime_error("Parcel object at offset " + std::to_string(offset) + " is out of bounds");
        }

        binder_object_header header;

        std::memcpy(&header, data.data() + offset, sizeof(header));

        std::size_t object_size = sizeof(flat_binder_object);

        switch (header.type) {
        case BINDER_TYPE_BINDER:
        case BINDER_TYPE_HANDLE:
            // libbinder appends a 32-bit stability value to Binder references.
            object_size += sizeof(std::int32_t);
            break;
        case BINDER_TYPE_FD:
            break;
        default:
            throw std::runtime_error("unsupported Parcel object type " + std::to_string(header.type));
        }

        if (object_size > data.size() - offset) {
            throw std::runtime_error("Parcel object at offset " + std::to_string(offset) + " is out of bounds");
        }

        const std::size_t end = offset + object_size;

        parcel.setDataPosition(offset);

        std::int32_t slot_status;

        if (header.type == BINDER_TYPE_FD) {
            if (blackhole.value < 0) {
                blackhole = OwnedFd{::open("/dev/null", O_RDWR | O_CLOEXEC)};
            }

            if (blackhole.value < 0) {
                throw std::runtime_error("could not open /dev/null");
            }

            slot_status = parcel.writeDupFileDescriptor(blackhole.value);
        } else {
            slot_status = parcel.writeStrongBinder(sp<android::IBinder>{});
        }

        if (slot_status != 0) {
            throw std::runtime_error(std::string{"could not write a placeholder object: "} + std::to_string(slot_status));
        }

        if (parcel.dataPosition() != end) {
            throw std::runtime_error("the placeholder object has an unexpected length");
        }

        previous_end = end;
    }

    parcel.setDataPosition(0);
}

} // namespace amic::parcel
