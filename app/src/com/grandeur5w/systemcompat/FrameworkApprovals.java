package com.grandeur5w.systemcompat;

/** K8 GL3HEV V039 exact framework pins and required canonical paths for K8 GL3 ICE. */
public final class FrameworkApprovals {
    private FrameworkApprovals() {}
    public static final String[] REQUIRED_PATHS = new String[] {
        "/system/framework/automotive.odex",
        "/system/framework/com.hkmc.ext.hcan.odex",
        "/system/framework/com.infobank.odex",
        "/system/framework/framework2.odex",
        "/system/bin/hscand",
        "/system/framework/automotive-service.jar",
        "/system/framework/automotive-service.odex"
    };
    public static final FrameworkStateVerifier.Manifest MANIFEST=new FrameworkStateVerifier.Manifest(
        new FrameworkStateVerifier.Entry[]{
            new FrameworkStateVerifier.Entry("/system/framework/automotive.odex","b4fdce93607f3a2fb7cbd9cdb49d8bf85a40fa1277f454b43f4ebf08c0c03128",5338976L),
            new FrameworkStateVerifier.Entry("/system/framework/com.hkmc.ext.hcan.odex","f3d21da9bb41a047c8180f345944de96241021ab8ef754e655d02ea46f325bba",219312L),
            new FrameworkStateVerifier.Entry("/system/framework/com.infobank.odex","2e427e528553a3af48381c330afa9cddc5cd6ef816c1ea569435347b3f4bdcce",3407272L),
            new FrameworkStateVerifier.Entry("/system/framework/framework2.odex","a84e2a775b701132b04a1861730a1bb3cfc2e27fc93e20bcc6308a9ddc5d6a6e",1921272L),
            new FrameworkStateVerifier.Entry("/system/bin/hscand","04ad3867bfc4a7382c5c5fb5430916bcaa1646ab5cb78eacfdef6a3c72116f0f",13584L)
        },
        new FrameworkStateVerifier.Entry("/system/framework/automotive-service.jar","7827452d33cbf3627ec9994bee8038ab83725e306a80bd342c3cd1a2f0d93e85",313L),
        new FrameworkStateVerifier.Entry("/system/framework/automotive-service.odex","0d35300010e898380bd9fa47426e9d6bcf957554c9d61e73e15150c162fba405",4931848L),
        null
    );
}
