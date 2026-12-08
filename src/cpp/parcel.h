#pragma once

#include <cstddef>
#include <cstdint>

#include <rust/cxx.h>

// Copies raw Parcel bytes and object offsets, and restores them with inert Binder/FD placeholders.
namespace amic::parcel {

struct ParcelInfo;

ParcelInfo parcel_info(std::size_t parcel);
void copy_parcel_data(std::size_t parcel, rust::Slice<std::uint8_t> data,
                      rust::Slice<std::uint32_t> offsets);
void restore_parcel_data(std::size_t parcel, rust::Slice<const std::uint8_t> data,
                         rust::Slice<const std::uint32_t> offsets);

} // namespace amic::parcel
