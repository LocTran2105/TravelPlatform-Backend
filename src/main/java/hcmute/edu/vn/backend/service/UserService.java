package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.EmailVerificationDtos.CodeSentResponse;
import hcmute.edu.vn.backend.dto.UpdateProfileRequest;
import hcmute.edu.vn.backend.dto.UserMinimalDTO;
import hcmute.edu.vn.backend.dto.UserProfileDTO;
import hcmute.edu.vn.backend.entity.EmailVerificationCode;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.FollowRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final FollowRepository followRepository;

    private final VerificationCodeService verificationCodeService;

    private final MailService mailService;

    private final hcmute.edu.vn.backend.security.JwtUtils jwtUtils;

    private final CloudinaryService cloudinaryService;

    // 1. Lấy thông tin User
    public UserProfileDTO getUserProfile(String email) throws Exception {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        return UserProfileDTO.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phoneNumber(user.getPhoneNumber())
                .username(user.getUsername())
                .avatar(user.getAvatar())
                .role(user.getRole())
                .build();
    }

    // 2. Cập nhật thông tin User
    @Transactional
    public void updateProfile(String email, UpdateProfileRequest request) throws Exception {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        String fullName = request.getFullName() == null ? "" : request.getFullName().trim();
        if (fullName.isEmpty()) throw new Exception("Họ và tên không được để trống");
        if (fullName.length() > 150) throw new Exception("Họ và tên quá dài");

        // Rỗng -> null (cột phone_number là UNIQUE, không cho nhiều giá trị '')
        String phone = request.getPhoneNumber() == null ? null : request.getPhoneNumber().trim();
        if (phone != null && phone.isEmpty()) phone = null;
        if (phone != null) {
            if (phone.length() > 20) throw new Exception("Số điện thoại không hợp lệ");
            Optional<User> holder = userRepository.findByPhoneNumber(phone);
            if (holder.isPresent() && !holder.get().getId().equals(user.getId())) {
                throw new Exception("Số điện thoại đã được sử dụng");
            }
        }

        String newUsername = request.getUsername() == null ? "" : request.getUsername().trim().toLowerCase();
        if (!newUsername.isEmpty() && !newUsername.equals(user.getUsername())) {
            if (!newUsername.matches("^[a-z0-9][a-z0-9._-]{1,8}[a-z0-9]$")) {
                throw new Exception("Username dài 3-10 ký tự, chỉ gồm chữ thường, số và . _ - ; phải bắt đầu và kết thúc bằng chữ hoặc số.");
            }
            Optional<User> holder = userRepository.findByUsername(newUsername);
            if (holder.isPresent() && !holder.get().getId().equals(user.getId())) {
                throw new Exception("Username này đã có người sử dụng");
            }
            user.setUsername(newUsername);
        }

        user.setFullName(fullName);
        user.setPhoneNumber(phone);
        userRepository.save(user);
    }

    private static final long MAX_AVATAR_BYTES = 5L * 1024 * 1024;

    /** Đổi ảnh đại diện (file = null để gỡ ảnh). Trả về URL ảnh mới (hoặc null). */
    @Transactional
    public String updateAvatar(String email, org.springframework.web.multipart.MultipartFile file) throws Exception {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));
        String url = null;
        if (file != null) {
            MediaFileValidator.requireImage(file);
            if (file.getSize() > MAX_AVATAR_BYTES) {
                throw new Exception("Ảnh đại diện tối đa 5MB.");
            }
            url = cloudinaryService.uploadFile(file, "avatars");
        }
        user.setAvatar(url);
        userRepository.save(user);
        return url;
    }

    // 3. Đổi mật khẩu (2 bước: kiểm tra mật khẩu cũ + gửi mã về email -> nhập đúng mã mới đổi)

    /** Bước 1: kiểm tra mật khẩu hiện tại, giữ mật khẩu mới (đã băm) chờ xác nhận và gửi mã 6 số về email. */
    public CodeSentResponse requestPasswordChange(String email, String oldPassword, String newPassword) throws Exception {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        if (oldPassword == null || !passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new Exception("Mật khẩu hiện tại không chính xác");
        }
        PasswordPolicy.requireValid(newPassword);
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new Exception("Mật khẩu mới phải khác mật khẩu hiện tại");
        }

        return verificationCodeService.sendCode(user, EmailVerificationCode.CHANGE_PASSWORD,
                passwordEncoder.encode(newPassword));
    }

    /** Gửi lại mã cho yêu cầu đổi mật khẩu đang chờ (giữ nguyên mật khẩu mới đã nhập). */
    public CodeSentResponse resendPasswordChangeCode(String email) throws Exception {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));
        EmailVerificationCode pending = verificationCodeService.findPending(user.getId(), EmailVerificationCode.CHANGE_PASSWORD);
        if (pending == null || pending.getPendingPasswordHash() == null) {
            throw new Exception("Không có yêu cầu đổi mật khẩu nào đang chờ. Vui lòng nhập lại mật khẩu.");
        }
        return verificationCodeService.sendCode(user, EmailVerificationCode.CHANGE_PASSWORD,
                pending.getPendingPasswordHash());
    }

    /** Bước 2: nhập đúng mã thì áp dụng mật khẩu mới và gửi email thông báo. */
    // Cố ý: checked Exception (sai mã) vẫn commit để lưu số lần nhập sai; RuntimeException thì rollback như mặc định.
    @Transactional(rollbackFor = RuntimeException.class, noRollbackFor = Exception.class)
    public String confirmPasswordChange(String email, String code) throws Exception {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        // Sai mã: checked Exception nên số lần nhập sai vẫn được lưu (không rollback)
        EmailVerificationCode record = verificationCodeService.consume(user.getId(), EmailVerificationCode.CHANGE_PASSWORD, code);
        if (record.getPendingPasswordHash() == null) {
            throw new Exception("Yêu cầu đổi mật khẩu không hợp lệ. Vui lòng thử lại.");
        }

        user.setPasswordHash(record.getPendingPasswordHash());
        user.setPasswordChangedAt(java.time.LocalDateTime.now());
        userRepository.save(user);
        mailService.sendPasswordChangedNotice(user.getEmail(), user.getFullName());
        // Các phiên đăng nhập cũ (thiết bị khác) hết hiệu lực; phiên hiện tại nhận token mới.
        return jwtUtils.generateJwtTokenFromEmail(user.getEmail());
    }

    //4. Trang hồ sơ cá nhân, hiển thị thông tin
    public UserMinimalDTO getPublicProfile(String username, String currentUserEmail) throws Exception {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        boolean isFollowedByMe = false;
        boolean isFollowingMe = false;

        // Nếu có người đang đăng nhập vào xem trang, kiểm tra trạng thái Follow 2 chiều
        if (currentUserEmail != null) {
            java.util.Optional<User> currentUserOpt = userRepository.findByEmail(currentUserEmail);
            if (currentUserOpt.isPresent()) {
                User currentUser = currentUserOpt.get();
                if (!currentUser.getId().equals(user.getId())) {
                    isFollowedByMe = followRepository.existsByFollowerAndFollowed(currentUser, user); // Mình có follow họ không?
                    isFollowingMe = followRepository.existsByFollowerAndFollowed(user, currentUser); // Họ có follow mình không?
                }
            }
        }

        return hcmute.edu.vn.backend.dto.UserMinimalDTO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .fullName(user.getFullName())
                .avatar(user.getAvatar() != null ? user.getAvatar() : "")
                .FollowedByMe(isFollowedByMe)
                .FollowingMe(isFollowingMe)
                .build();
    }
}