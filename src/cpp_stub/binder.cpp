// Link-time exports for the platform's libbinder.so.
#include <binder/Parcel.h>

namespace android {

Parcel::Parcel() { __builtin_trap(); }
Parcel::~Parcel() { __builtin_trap(); }
const uint8_t *Parcel::data() const { __builtin_trap(); }
size_t Parcel::dataSize() const { __builtin_trap(); }
size_t Parcel::dataPosition() const { __builtin_trap(); }
void Parcel::setDataPosition(size_t) const { __builtin_trap(); }
int32_t Parcel::setData(const uint8_t *, size_t) { __builtin_trap(); }
bool Parcel::isForRpc() const { __builtin_trap(); }
size_t Parcel::objectsCount() const { __builtin_trap(); }
int32_t Parcel::writeStrongBinder(const sp<IBinder> &) { __builtin_trap(); }
int32_t Parcel::writeDupFileDescriptor(int) { __builtin_trap(); }

} // namespace android
