package cn.merchant.promoter;

class Problem extends RuntimeException {
    final int status;
    final String code;
    Problem(int status, String message) { this(status, message, ""); }
    Problem(int status, String message, String code) {
        super(message);
        this.code = code;
        this.status = status;
    }
}
