//! The lifetime of this renderer belongs to PreviewEngine's GL worker.
//! SPIR-V is linked into each ABI. No filesystem access or shader compiler at runtime.
use std::ffi::c_void;

#[repr(C)]
struct Grade {
    profile: i32, lut: i32, clean: i32, original: i32,
    video: i32, portrait: i32, shadows: i32, cinema: i32,
    curve: f32, strength: f32, tone: f32, contrast: f32,
    vignette: f32, grain: f32, warmth: f32, tint: f32, log: i32,
}
fn unpack(p: &[f32]) -> Option<Grade> {
    if p.len()!=11 || !p.iter().all(|x| x.is_finite()) || !(0.0..=3.0).contains(&p[0])
        || !(0.0..=2.0).contains(&p[1]) { return None }
    let flags=p[2] as i32;
    Some(Grade {
        profile:p[0] as i32, lut:p[1] as i32, clean:flags&1, original:(flags>>1)&1,
        video:(flags>>2)&1,portrait:(flags>>3)&1,shadows:(flags>>4)&1,
        cinema:(flags>>5)&1,log:(flags>>6)&1,
        curve:p[3],strength:p[4],tone:p[5],contrast:p[6],vignette:p[7],grain:p[8],
        warmth:p[9],tint:p[10],
    })
}
#[repr(align(4))]
struct Shader<const N: usize>([u8;N]);
macro_rules! spv {
    ($file:literal) => { Shader::<{include_bytes!($file).len()}>(*include_bytes!($file)) }
}
static VERT:Shader<{include_bytes!("../shaders/grade.vert.spv").len()}>=spv!("../shaders/grade.vert.spv");
static FRAG:Shader<{include_bytes!("../shaders/grade.frag.spv").len()}>=spv!("../shaders/grade.frag.spv");
extern "C" {
    fn ish_driver_open(w:u32,h:u32,v:*const u8,vs:usize,f:*const u8,fs:usize,ids:*mut i32)->*mut c_void;
    fn ish_driver_draw(driver:*mut c_void,grade:*const Grade)->i32;
    fn ish_driver_close(driver:*mut c_void);
}
#[no_mangle]
pub unsafe extern "C" fn ish_vk_open(width:i32,height:i32,ids:*mut i32)->*mut c_void {
    if ids.is_null() || !(2..=8192).contains(&width) || !(2..=8192).contains(&height) {
        return std::ptr::null_mut()
    }
    ish_driver_open(width as u32,height as u32,VERT.0.as_ptr(),VERT.0.len(),FRAG.0.as_ptr(),FRAG.0.len(),ids)
}
#[no_mangle]
pub unsafe extern "C" fn ish_vk_frame(driver:*mut c_void,params:*const f32)->i32 {
    if driver.is_null() || params.is_null() {return 0}
    let Some(g)=unpack(std::slice::from_raw_parts(params,11)) else {return 0};
    ish_driver_draw(driver,&g)
}
#[no_mangle]
pub unsafe extern "C" fn ish_vk_close(driver:*mut c_void) {
    if !driver.is_null() {ish_driver_close(driver)}
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn constants_and_flags() {
        assert_eq!(std::mem::size_of::<Grade>(),68);
        let mut v=[0.0;11];
        v[2]=85.;v[4]=0.8;
        let result=unpack(&v).unwrap();
        assert_eq!((result.log,result.clean,result.video,result.cinema,result.strength),(1,1,1,0,0.8));
        v[9]=f32::NAN;
        assert!(unpack(&v).is_none());
    }
    #[test] fn aligned_spirv() {
        for bytes in [&VERT.0[..],&FRAG.0[..]] {
            assert_eq!(&bytes[..4],&[0x03,0x02,0x23,0x07]);
            assert_eq!(bytes.len()%4,0);
            assert_eq!(bytes.as_ptr() as usize%4,0);
        }
    }
}
