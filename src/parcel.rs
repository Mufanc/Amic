use serde::{Deserialize, Serialize};

#[cxx::bridge(namespace = "amic::parcel")]
mod ffi {
    struct ParcelInfo {
        data_size: usize,
        object_count: usize,
    }

    unsafe extern "C++" {
        include!("parcel.h");

        unsafe fn parcel_info(parcel: usize) -> Result<ParcelInfo>;
        unsafe fn copy_parcel_data(
            parcel: usize,
            data: &mut [u8],
            offsets: &mut [u32],
        ) -> Result<()>;
        unsafe fn restore_parcel_data(parcel: usize, data: &[u8], offsets: &[u32]) -> Result<()>;
    }
}

#[derive(Serialize, Deserialize)]
pub struct ParcelData {
    pub data: Vec<u8>,
    pub offsets: Vec<u32>,
}

pub fn has_objects(parcel: usize) -> anyhow::Result<bool> {
    Ok(unsafe { ffi::parcel_info(parcel) }?.object_count != 0)
}

pub fn extract(parcel: usize) -> anyhow::Result<ParcelData> {
    let info = unsafe { ffi::parcel_info(parcel) }?;
    let mut parcel_data = ParcelData {
        data: vec![0_u8; info.data_size],
        offsets: vec![0_u32; info.object_count],
    };

    unsafe { ffi::copy_parcel_data(parcel, &mut parcel_data.data, &mut parcel_data.offsets) }?;

    Ok(parcel_data)
}

pub fn restore(parcel: usize, parcel_data: &ParcelData) -> anyhow::Result<()> {
    unsafe { ffi::restore_parcel_data(parcel, &parcel_data.data, &parcel_data.offsets) }?;

    Ok(())
}
