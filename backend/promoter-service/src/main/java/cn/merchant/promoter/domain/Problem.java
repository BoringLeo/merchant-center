package cn.merchant.promoter.domain;

public class Problem extends RuntimeException {
    public final int status;
    public final String code;
    public Problem(int status, String message) { this(status, message, ""); }
    public Problem(int status, String message, String code) {
        super(message);
        this.code = code;
        this.status = status;
    }
}
