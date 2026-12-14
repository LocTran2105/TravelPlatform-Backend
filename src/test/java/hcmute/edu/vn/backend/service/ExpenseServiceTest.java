package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ExpenseOverviewResponse;
import hcmute.edu.vn.backend.dto.ExpenseRequest;
import hcmute.edu.vn.backend.dto.ExpenseResponse;
import hcmute.edu.vn.backend.dto.SettlementResponse;
import hcmute.edu.vn.backend.entity.Expense;
import hcmute.edu.vn.backend.entity.ExpenseSplit;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripMember;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.ExpenseRepository;
import hcmute.edu.vn.backend.repository.TripDestinationRepository;
import hcmute.edu.vn.backend.repository.TripMemberRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Mô-đun EXP – kiểm thử đơn vị ExpenseService (chi phí chung, AC-EXP-01..03, UC_38, UC_39).
 * Chuyến đi 7 của A (chủ); B, C là người chỉnh sửa; V là người chỉ xem (không tham gia chia tiền).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ExpenseServiceTest {

    private static final Long TRIP_ID = 7L;

    @Mock ExpenseRepository expenseRepository;
    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock TripMemberRepository tripMemberRepository;
    @Mock TripDestinationRepository tripDestinationRepository;
    @Mock TripAccessService accessService;
    @Mock TripActivityService activityService;

    @InjectMocks ExpenseService service;

    private User a, b, c, v, stranger;
    private Trip trip;
    private final List<Expense> expenses = new ArrayList<>();

    private static User user(long id, String name) {
        User u = new User();
        u.setId(id);
        u.setFullName(name);
        u.setEmail(name.toLowerCase().replace(" ", ".") + "@test.com");
        return u;
    }

    private TripMember member(User u, String role) {
        TripMember m = new TripMember();
        m.setTrip(trip);
        m.setUser(u);
        m.setRole(role);
        return m;
    }

    @BeforeEach
    void setUp() {
        a = user(1, "User A");
        b = user(2, "User B");
        c = user(3, "User C");
        v = user(4, "User V");
        stranger = user(9, "Stranger");
        trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setUser(a);
        trip.setEndDate(LocalDate.now().plusDays(10));
        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripId(TRIP_ID))
                .thenReturn(List.of(member(b, "EDITOR"), member(c, "EDITOR"), member(v, "VIEWER")));
        for (User u : List.of(a, b, c, v, stranger)) {
            when(userRepository.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        }
        for (User u : List.of(b, c, v)) {
            when(tripMemberRepository.existsByTripIdAndUserEmail(TRIP_ID, u.getEmail())).thenReturn(true);
        }
        when(accessService.requireEdit(eq(TRIP_ID), anyString())).thenReturn(trip);
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> {
            Expense e = inv.getArgument(0);
            if (e.getId() == null) e.setId(100L + expenses.size());
            return e;
        });
        when(expenseRepository.findAllWithDetailsByTripId(TRIP_ID)).thenReturn(expenses);
    }

    private static ExpenseRequest req(String amount, Long payerId, Long... splitIds) {
        ExpenseRequest r = new ExpenseRequest();
        r.setTitle("Ăn tối");
        r.setCategory("FOOD");
        r.setAmount(amount == null ? null : new BigDecimal(amount));
        r.setPayerId(payerId);
        r.setSplitUserIds(List.of(splitIds));
        return r;
    }

    /** Khoản chi đã lưu: payer trả amount, chia đều cho debtors (số chia hết). */
    private Expense existing(long id, User payer, String amount, User... debtors) {
        Expense e = new Expense();
        e.setId(id);
        e.setTrip(trip);
        e.setPayer(payer);
        e.setTitle("Khoản " + id);
        e.setCategory("OTHER");
        e.setAmount(new BigDecimal(amount));
        e.setExpenseDate(LocalDate.now().minusDays(id));
        e.setCreatedAt(LocalDateTime.now());
        BigDecimal share = new BigDecimal(amount).divide(BigDecimal.valueOf(debtors.length));
        for (User d : debtors) {
            ExpenseSplit s = new ExpenseSplit();
            s.setExpense(e);
            s.setUser(d);
            s.setAmountOwed(share);
            e.getSplits().add(s);
        }
        expenses.add(e);
        when(expenseRepository.findById(id)).thenReturn(Optional.of(e));
        return e;
    }

    private static List<BigDecimal> owed(ExpenseResponse res) {
        return res.getSplits().stream().map(ExpenseResponse.SplitInfo::getAmountOwed).toList();
    }

    @Nested
    @DisplayName("AC-EXP-01 – thêm khoản chi")
    class Add {

        @Test
        @DisplayName("TC-EXP-001 (đơn vị): 300.000đ chia đều A, B, C → mỗi người 100.000đ; ghi lịch sử EXPENSE_ADDED")
        void evenSplit() throws Exception {
            ExpenseResponse res = service.addExpense(TRIP_ID, req("300000", null, 1L, 2L, 3L), a.getEmail());
            assertThat(res.getPayerId()).isEqualTo(1L);
            assertThat(owed(res)).extracting(BigDecimal::intValue).containsExactly(100000, 100000, 100000);
            verify(activityService).log(eq(trip), eq(a), eq(TripActivityService.EXPENSE_ADDED), eq("EXPENSE"), any(), eq("Ăn tối"), eq("300000"));
        }

        @Test
        @DisplayName("TC-EXP-002: 100.000đ chia 3 người → 33.334 / 33.333 / 33.333, tổng đúng bằng số tiền")
        void remainderGoesToFirst() throws Exception {
            ExpenseResponse res = service.addExpense(TRIP_ID, req("100000", null, 1L, 2L, 3L), a.getEmail());
            assertThat(owed(res)).extracting(BigDecimal::intValue).containsExactly(33334, 33333, 33333);
            assertThat(owed(res).stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("100000");
        }

        @Test
        @DisplayName("TC-EXP-003: Không chọn người chia → người trả chịu toàn bộ; danh mục trống → OTHER; tên trống → tên danh mục")
        void defaults() throws Exception {
            ExpenseRequest r = req("50000", 2L);
            r.setTitle(" ");
            r.setCategory(null);
            ExpenseResponse res = service.addExpense(TRIP_ID, r, a.getEmail());
            assertThat(res.getPayerId()).isEqualTo(2L);
            assertThat(res.getSplits()).singleElement()
                    .satisfies(s -> assertThat(s.getUserId()).isEqualTo(2L));
            assertThat(res.getCategory()).isEqualTo("OTHER");
            assertThat(res.getTitle()).isEqualTo("OTHER");
            assertThat(res.getExpenseDate()).isEqualTo(LocalDate.now());
        }

        @Test
        @DisplayName("TC-EXP-004 (đơn vị): Thiếu số tiền, số tiền 0 hoặc âm → từ chối, không lưu")
        void nonPositiveAmount_isRejected() {
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, req(null, null), a.getEmail())).hasMessage("Vui lòng nhập số tiền");
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, req("0", null), a.getEmail())).hasMessage("Số tiền phải lớn hơn 0");
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, req("-1", null), a.getEmail())).hasMessage("Số tiền phải lớn hơn 0");
            verify(expenseRepository, never()).save(any());
        }

        @Test
        @DisplayName("TC-EXP-005: 1.000.000.000.000đ được chấp nhận; 1.000.000.000.001đ bị từ chối; 1.234,5đ làm tròn 1.235đ")
        void amountBoundaries() throws Exception {
            assertThat(service.addExpense(TRIP_ID, req("1000000000000", null), a.getEmail()).getAmount())
                    .isEqualByComparingTo("1000000000000");
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, req("1000000000001", null), a.getEmail()))
                    .hasMessage("Số tiền quá lớn");
            assertThat(service.addExpense(TRIP_ID, req("1234.5", null), a.getEmail()).getAmount())
                    .isEqualByComparingTo("1235");
        }

        @Test
        @DisplayName("TC-EXP-006 (đơn vị): Danh mục không thuộc 12 loại → từ chối; chữ thường được chuẩn hóa")
        void category() throws Exception {
            ExpenseRequest bad = req("1000", null);
            bad.setCategory("CASINO");
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, bad, a.getEmail())).hasMessage("Danh mục chi phí không hợp lệ");
            ExpenseRequest lower = req("1000", null);
            lower.setCategory(" lodging ");
            assertThat(service.addExpense(TRIP_ID, lower, a.getEmail()).getCategory()).isEqualTo("LODGING");
        }

        @Test
        @DisplayName("TC-EXP-007: Người trả hoặc người được chia là người ngoài hoặc người chỉ xem (VIEWER) → từ chối")
        void payerAndDebtorsMustBeMembers() {
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, req("1000", 9L), a.getEmail()))
                    .hasMessage("Người trả tiền phải là thành viên của chuyến đi");
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, req("1000", 4L), a.getEmail()))
                    .hasMessage("Người trả tiền phải là thành viên của chuyến đi");
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, req("1000", null, 1L, 4L), a.getEmail()))
                    .hasMessage("Người được chia tiền phải là thành viên của chuyến đi");
            verify(expenseRepository, never()).save(any());
        }

        @Test
        @DisplayName("TC-EXP-008: Ngày chi: đúng ngày kết thúc chuyến được, sau 1 ngày bị từ chối; quá 2 năm trước bị từ chối")
        void expenseDateBoundaries() {
            LocalDate today = LocalDate.of(2027, 1, 1);
            LocalDate tripEnd = LocalDate.of(2027, 1, 20);
            assertThatCode(() -> ExpenseService.checkExpenseDate(tripEnd, tripEnd, today)).doesNotThrowAnyException();
            assertThatThrownBy(() -> ExpenseService.checkExpenseDate(tripEnd.plusDays(1), tripEnd, today))
                    .hasMessage("Ngày chi không được sau ngày kết thúc chuyến đi");
            // Chuyến đã kết thúc: muộn nhất là ngày mai (lệch múi giờ)
            assertThatCode(() -> ExpenseService.checkExpenseDate(today.plusDays(1), LocalDate.of(2026, 12, 1), today)).doesNotThrowAnyException();
            assertThatCode(() -> ExpenseService.checkExpenseDate(today.minusYears(2), tripEnd, today)).doesNotThrowAnyException();
            assertThatThrownBy(() -> ExpenseService.checkExpenseDate(today.minusYears(2).minusDays(1), tripEnd, today))
                    .hasMessage("Ngày chi quá xa trong quá khứ");
        }

        @Test
        @DisplayName("TC-EXP-009 (đơn vị): Người chỉ xem (VIEWER) thêm khoản chi → 403, không lưu, không ghi lịch sử")
        void viewerCannotAdd() {
            when(accessService.requireEdit(TRIP_ID, v.getEmail()))
                    .thenThrow(new TripAccessException(HttpStatus.FORBIDDEN, "Bạn không có quyền chỉnh sửa chuyến đi này"));
            assertThatThrownBy(() -> service.addExpense(TRIP_ID, req("50000", null, 4L), v.getEmail()))
                    .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
            verify(expenseRepository, never()).save(any());
            verifyNoInteractions(activityService);
        }
    }

    @Nested
    @DisplayName("AC-EXP-02 – xem, sửa, xóa khoản chi")
    class ViewEditDelete {

        @Test
        @DisplayName("TC-EXP-010 (đơn vị): Danh sách mới nhất trước, tổng chi đúng; người chỉ xem cũng xem được")
        void overview() throws Exception {
            existing(1, a, "300000", a, b, c);
            existing(2, b, "60000", a, b, c);
            ExpenseOverviewResponse res = service.getOverview(TRIP_ID, v.getEmail());
            assertThat(res.getTotalSpent()).isEqualByComparingTo("360000");
            assertThat(res.getExpenses()).extracting(ExpenseResponse::getId).containsExactly(1L, 2L); // ngày chi 1 mới hơn
            assertThat(res.getMembers()).extracting(ExpenseOverviewResponse.MemberInfo::getUserId).containsExactly(1L, 2L, 3L);
        }

        @Test
        @DisplayName("TC-EXP-011 (đơn vị): Người ngoài xem chi phí hoặc quyết toán → 403 (TripAccessException)")
        void stranger_isForbidden() {
            assertThatThrownBy(() -> service.getOverview(TRIP_ID, stranger.getEmail()))
                    .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
            assertThatThrownBy(() -> service.calculateSettlement(TRIP_ID, stranger.getEmail()))
                    .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        @DisplayName("TC-EXP-012: Người trả sửa khoản chi → chia lại; chủ chuyến đi sửa và xóa khoản chi của người khác")
        void payerAndOwnerCanEditDelete() throws Exception {
            Expense e = existing(5, b, "90000", a, b, c);
            ExpenseResponse res = service.updateExpense(TRIP_ID, 5L, req("100000", null, 2L, 3L), b.getEmail());
            assertThat(owed(res)).extracting(BigDecimal::intValue).containsExactly(50000, 50000);
            assertThat(res.getPayerId()).isEqualTo(2L);

            service.updateExpense(TRIP_ID, 5L, req("90000", 2L, 1L, 2L, 3L), a.getEmail());
            service.deleteExpense(TRIP_ID, 5L, a.getEmail());
            verify(expenseRepository).delete(e);
        }

        @Test
        @DisplayName("TC-EXP-013 (đơn vị): Thành viên không phải người trả, không phải chủ sửa/xóa khoản chi → 403, không đổi")
        void otherMember_isForbidden() {
            existing(6, b, "90000", a, b, c);
            assertThatThrownBy(() -> service.updateExpense(TRIP_ID, 6L, req("1", null), c.getEmail()))
                    .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
            assertThatThrownBy(() -> service.deleteExpense(TRIP_ID, 6L, c.getEmail()))
                    .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
            verify(expenseRepository, never()).delete(any());
        }

        @Test
        @DisplayName("TC-EXP-014: Khoản chi thuộc chuyến khác hoặc không tồn tại → từ chối")
        void foreignExpense_isRejected() {
            Expense other = existing(7, a, "1000", a);
            Trip otherTrip = new Trip();
            otherTrip.setId(99L);
            other.setTrip(otherTrip);
            when(expenseRepository.findById(8L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.deleteExpense(TRIP_ID, 7L, a.getEmail())).hasMessage("Khoản chi không thuộc chuyến đi này");
            assertThatThrownBy(() -> service.updateExpense(TRIP_ID, 8L, req("1", null), a.getEmail())).hasMessage("Không tìm thấy khoản chi");
            verify(expenseRepository, never()).delete(any());
        }
    }

    @Nested
    @DisplayName("AC-EXP-03 – quyết toán")
    class Settlement {

        @Test
        @DisplayName("TC-EXP-015 (đơn vị): A trả 300k, B trả 60k, đều chia A/B/C → số dư +180k/−60k/−120k; C→A 120k, B→A 60k")
        void classicSettlement() throws Exception {
            existing(1, a, "300000", a, b, c);
            existing(2, b, "60000", a, b, c);
            SettlementResponse res = service.calculateSettlement(TRIP_ID, a.getEmail());

            assertThat(res.getBalances()).extracting(SettlementResponse.BalanceInfo::getUserId).containsExactly(1L, 2L, 3L);
            assertThat(res.getBalances()).extracting(x -> x.getBalance().intValue()).containsExactly(180000, -60000, -120000);
            assertThat(res.getTransfers()).hasSize(2);
            assertThat(res.getTransfers().get(0)).satisfies(t -> {
                assertThat(t.getFromUserId()).isEqualTo(3L);
                assertThat(t.getToUserId()).isEqualTo(1L);
                assertThat(t.getAmount()).isEqualByComparingTo("120000");
            });
            assertThat(res.getTransfers().get(1)).satisfies(t -> {
                assertThat(t.getFromUserId()).isEqualTo(2L);
                assertThat(t.getAmount()).isEqualByComparingTo("60000");
            });
        }

        @Test
        @DisplayName("TC-EXP-016: Chưa có khoản chi → mọi số dư bằng 0, không có giao dịch")
        void noExpenses() throws Exception {
            SettlementResponse res = service.calculateSettlement(TRIP_ID, a.getEmail());
            assertThat(res.getBalances()).allSatisfy(x -> assertThat(x.getBalance()).isZero());
            assertThat(res.getTransfers()).isEmpty();
        }

        @Test
        @DisplayName("TC-EXP-017: Nhiều khoản chi chéo nhau → tổng số dư bằng 0, số giao dịch ≤ số người − 1, mỗi người về 0 sau khi chuyển")
        void transfersSettleEveryone() throws Exception {
            existing(1, a, "120000", a, b, c);
            existing(2, b, "90000", b, c);
            existing(3, c, "30000", a, c);
            existing(4, a, "10000", a);
            SettlementResponse res = service.calculateSettlement(TRIP_ID, b.getEmail());

            BigDecimal sum = res.getBalances().stream().map(SettlementResponse.BalanceInfo::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(sum).isZero();
            assertThat(res.getTransfers().size()).isLessThanOrEqualTo(2);
            java.util.Map<Long, BigDecimal> after = new java.util.HashMap<>();
            res.getBalances().forEach(x -> after.put(x.getUserId(), x.getBalance()));
            res.getTransfers().forEach(t -> {
                after.merge(t.getFromUserId(), t.getAmount(), BigDecimal::add);
                after.merge(t.getToUserId(), t.getAmount().negate(), BigDecimal::add);
            });
            assertThat(after.values()).allSatisfy(x -> assertThat(x).isZero());
            verify(tripDestinationRepository, never()).findById(anyLong());
        }
    }
}
