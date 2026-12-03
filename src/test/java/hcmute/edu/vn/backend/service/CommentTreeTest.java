package hcmute.edu.vn.backend.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommentTreeTest {

    @Test
    void repliesOfRepliesBelongToTheRoot() {
        Map<Long, Long> parents = new HashMap<>();
        parents.put(1L, null);
        parents.put(2L, 1L);
        parents.put(3L, 2L);
        assertEquals(1L, CommentService.resolveRootId(1L, parents));
        assertEquals(1L, CommentService.resolveRootId(3L, parents));
    }

    @Test
    void missingParentMakesCommentARootAndCyclesTerminate() {
        Map<Long, Long> parents = new HashMap<>();
        parents.put(5L, 99L);
        assertEquals(5L, CommentService.resolveRootId(5L, parents));
        parents.put(7L, 8L);
        parents.put(8L, 7L);
        assertDoesNotThrow(() -> CommentService.resolveRootId(7L, parents));
    }

    @Test
    void expenseDateMustNotBeAfterTripOrTooOld() {
        LocalDate today = LocalDate.of(2026, 12, 3);
        LocalDate tripEnd = LocalDate.of(2026, 12, 20);
        assertDoesNotThrow(() -> ExpenseService.checkExpenseDate(null, tripEnd, today));
        assertDoesNotThrow(() -> ExpenseService.checkExpenseDate(tripEnd, tripEnd, today));
        assertDoesNotThrow(() -> ExpenseService.checkExpenseDate(today.minusMonths(3), tripEnd, today));
        assertDoesNotThrow(() -> ExpenseService.checkExpenseDate(today, LocalDate.of(2026, 11, 1), today));
        assertThrows(IllegalArgumentException.class, () -> ExpenseService.checkExpenseDate(tripEnd.plusDays(1), tripEnd, today));
        assertThrows(IllegalArgumentException.class, () -> ExpenseService.checkExpenseDate(today.minusYears(3), tripEnd, today));
    }
}
