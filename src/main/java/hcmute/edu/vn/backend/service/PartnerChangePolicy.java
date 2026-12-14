package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.PartnerBusiness;

/**
 * Khi nào thay đổi của Partner cần Admin duyệt lại.
 *
 * Địa điểm đã được duyệt: Partner tự cập nhật ảnh, giờ mở cửa, ghi chú, mô tả, liên hệ, giá...
 * và thay đổi hiện ngay, địa điểm vẫn công khai. Chỉ khi đổi danh tính (tên, loại hình, địa chỉ,
 * tọa độ) thì địa điểm mới về bản nháp để Admin kiểm tra lại vị trí.
 * Địa điểm chưa duyệt (nháp, bị từ chối) mọi thay đổi vẫn phải gửi duyệt như trước.
 */
final class PartnerChangePolicy {

    private PartnerChangePolicy() {
    }

    static boolean isApproved(PartnerBusiness business) {
        return "APPROVED".equalsIgnoreCase(business.getVerificationStatus());
    }

    static void ensureNotPendingReview(PartnerBusiness business, String message) {
        if ("PENDING_REVIEW".equalsIgnoreCase(business.getVerificationStatus())) {
            throw new IllegalStateException(message);
        }
    }

    /** Ảnh, giờ mở cửa, ghi chú: giữ nguyên trạng thái nếu đã duyệt, còn lại để ở bản nháp chờ gửi duyệt. */
    static void applyMinorChange(PartnerBusiness business) {
        if (!isApproved(business)) {
            resetToDraft(business);
        }
    }

    static void resetToDraft(PartnerBusiness business) {
        business.setVerificationStatus("DRAFT");
        business.setPublicationStatus("DRAFT");
        business.setVerifiedBy(null);
        business.setVerifiedAt(null);
        business.setRejectionReason(null);
    }
}
