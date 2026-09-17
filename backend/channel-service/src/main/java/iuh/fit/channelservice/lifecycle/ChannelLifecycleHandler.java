package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.model.ChannelType;

import java.util.Map;

/**
 * Phần riêng của từng loại kênh trong vòng đời kênh. {@link iuh.fit.channelservice.service.ChannelService}
 * giữ phần chung (quyền tenant, lọc khoá hệ thống, domain, inbox, lưu, xoá mềm) và gọi các
 * hook dưới đây theo đúng thứ tự:
 *
 * <pre>
 * Tạo:     validateAndNormalize -> lưu -> domain, inbox -> afterCreated -> (lưu lại nếu cần)
 *          -> afterCreateSaved; lỗi ở bất kỳ bước nào sau lần lưu đầu -> compensateCreate -> xoá kênh
 * Sửa:     gộp config -> domain, inbox -> validateAndNormalize -> đặt active, config
 *          -> beforeUpdateSave -> lưu (lỗi -> onUpdateSaveFailed) -> afterUpdateSaved
 * Bật tắt: beforeToggleSave -> đặt active -> lưu -> afterToggleSaved
 * Xoá:     beforeDeleteSave -> đánh dấu xoá mềm -> lưu -> afterDeleteSaved
 * </pre>
 */
public interface ChannelLifecycleHandler {

    ChannelType type();

    default void validateAndNormalize(ChannelOperation op) {
    }

    /** Giá trị cho unique index danh tính kênh; null nếu loại kênh không cần chặn trùng. */
    default String identityFingerprint(Map<String, Object> config) {
        return null;
    }

    /** Lỗi trả cho người dùng khi unique index danh tính chặn một lần lưu. */
    default IllegalArgumentException duplicateIdentityException() {
        return new IllegalArgumentException("Kênh này đã được kết nối ở một kênh khác.");
    }

    default void afterCreated(ChannelOperation op) {
    }

    default void afterCreateSaved(ChannelOperation op) {
    }

    default void compensateCreate(ChannelOperation op) {
    }

    default void beforeUpdateSave(ChannelOperation op) {
    }

    default void onUpdateSaveFailed(ChannelOperation op) {
    }

    default void afterUpdateSaved(ChannelOperation op) {
    }

    default void beforeToggleSave(ChannelOperation op) {
    }

    default void afterToggleSaved(ChannelOperation op) {
    }

    default void beforeDeleteSave(ChannelOperation op) {
    }

    default void afterDeleteSaved(ChannelOperation op) {
    }
}
