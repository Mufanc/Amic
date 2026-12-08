/*
 * Copyright (C) 2005 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#pragma once

#include <stddef.h>
#include <stdint.h>

namespace android {

class IBinder;
template <typename T> class sp;

// Trimmed from AOSP android-17.0.0_r1 libs/binder/include/binder/Parcel.h.
// Storage for the platform object is supplied separately.
class Parcel {
public:
    Parcel();
    ~Parcel();

    const uint8_t *data() const;
    size_t dataSize() const;
    size_t dataPosition() const;
    void setDataPosition(size_t pos) const;
    int32_t setData(const uint8_t *buffer, size_t len);
    bool isForRpc() const;
    size_t objectsCount() const;
    int32_t writeStrongBinder(const sp<IBinder> &val);
    int32_t writeDupFileDescriptor(int fd);
};

} // namespace android
