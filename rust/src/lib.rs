//! Pack Android YUV_420_888 directly into one NV21 allocation. U and V may
//! alias each other (different offsets into the same interleaved camera buffer).
use std::slice;
fn pack(src: &[u8], dst: &mut [u8], row: usize, pixel: usize, w: usize, h: usize,
        offset: usize, step: usize) -> bool {
    if w==0 || h==0 || row==0 || pixel==0 || !(step==1 || step==2) { return false; }
    // Do not interpret overlapping rows as valid image data. Android can omit
    // the trailing padding of the last row, but each active row must still fit.
    if (w-1).checked_mul(pixel).map_or(true,|last|last>=row) {return false;}
    let end=|stride:usize,skip:usize,base:usize| (h-1).checked_mul(stride)?
        .checked_add((w-1).checked_mul(skip)?)?.checked_add(base);
    let Some(out_row)=w.checked_mul(step) else {return false};
    if end(row,pixel,0).map_or(true,|v| v>=src.len()) ||
       end(out_row,step,offset).map_or(true,|v| v>=dst.len()) {return false;}
    for y in 0..h {
        let a=&src[y*row..];
        let b=&mut dst[offset+y*out_row..];
        match (step,pixel) {
            (1,1) => b[..w].copy_from_slice(&a[..w]),
            (2,1) => for i in 0..w { b[2*i]=a[i]; },
            (2,2) => for i in 0..w { b[2*i]=a[2*i]; },
            _ => for i in 0..w { b[i*step]=a[i*pixel]; }
        }
    }
    true
}
/// # Safety
/// The JNI shim borrows a valid direct image plane and a disjoint, pinned output
/// array for this call only. No pointer is retained or handed to another thread.
#[no_mangle]
pub unsafe extern "C" fn ish_pack(src:*const u8, n:usize, dst:*mut u8, len:usize,
    row:usize,pixel:usize,w:usize,h:usize,off:usize,step:usize)->u8 {
    if src.is_null() || dst.is_null() || n>isize::MAX as usize || len>isize::MAX as usize { return 0; }
    pack(slice::from_raw_parts(src,n),slice::from_raw_parts_mut(dst,len),row,pixel,w,h,off,step) as u8
}
#[cfg(test)]
mod tests{
    use super::*;
    #[test] fn all_strides(){
        for w in 1..37 { for h in 1..11 { for px in 1..5 { for step in 1..3 {
            let row=w*px+11; let src: Vec<_>=(0..(h-1)*row+(w-1)*px+1).map(|x|x as u8).collect();
            let mut dst=vec![255; w*h*step+10];let mut expected=dst.clone();
            for y in 0..h {for x in 0..w {expected[9+(y*w+x)*step]=src[y*row+x*px]}}
            assert!(pack(&src,&mut dst,row,px,w,h,9,step));assert_eq!(dst,expected);
        }}}}
    }
    #[test] fn padded_interleaved_chroma() {
        let mut out=[0;8];
        let uv=[2,1,4,3,0,0,6,5,8,7];
        assert!(pack(&uv[1..],&mut out,6,2,2,2,0,2));
        assert!(pack(&uv,&mut out,6,2,2,2,1,2));
        assert_eq!(out,[1,2,3,4,5,6,7,8]);
        assert!(!pack(&uv,&mut out,2,2,2,2,1,2));
    }
    #[test] fn short_and_overflow(){
        let mut out=[5;8];
        for (row,w,h) in [(4,1,3),(2,2,2),(3,usize::MAX,2),(usize::MAX,2,3),(1,0,1)]{
            assert!(!pack(&[1;3],&mut out,row,1,w,h,1,2));assert_eq!(out,[5;8]);
        }
    }
}
mod vulkan;
