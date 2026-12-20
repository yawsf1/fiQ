package ma.fiq.common.web;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

public record PageResult<T>(List<T> items, long total, int page, int size) {
    public static <E, T> PageResult<T> of(Page<E> page, Function<E, T> map) {
        return new PageResult<>(page.getContent().stream().map(map).toList(), page.getTotalElements(), page.getNumber(), page.getSize());
    }
}
