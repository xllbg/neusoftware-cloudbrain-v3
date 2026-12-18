package com.neuedu.cloudhospital.modules.prescription.service;

public class RxFailure extends RuntimeException {
    public final int status;
    public RxFailure(int status,String message) { super(message); this.status=status; }
    public static void require(boolean ok,int code,String message) {
        if (!ok) throw new RxFailure(code,message);
    }
}
