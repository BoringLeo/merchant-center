package cn.merchant.callback.infrastructure.persistence;

import java.util.function.IntSupplier;
import org.springframework.dao.DuplicateKeyException;

final class Inserts {
    private Inserts() {}

    /** 仅将唯一键冲突视作已处理，连接或其他约束错误继续上抛。 */
    static boolean once(IntSupplier insert) {
        try {
            if (insert.getAsInt() != 1) throw new IllegalStateException("Expected a single new row");
            return true;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }
}
