package cn.merchant.common.domain;

/** Safe to expose to the caller. Technical failures must be handled separately. */
public class BusinessException extends RuntimeException {
    private final int status;

    public BusinessException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }

    public static BusinessException invalid(String message) {
        return new BusinessException(400, message);
    }
}
