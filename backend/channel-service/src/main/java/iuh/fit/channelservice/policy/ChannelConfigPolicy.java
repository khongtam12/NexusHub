package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;

import java.util.Set;

/**
 * Khai báo các khoá đặc biệt trong config JSONB của một loại kênh.
 *
 * Implementation phải là bean nhẹ, không phụ thuộc repository, client hay service:
 * {@link iuh.fit.channelservice.util.ChannelConfigCryptoConverter} được Hibernate
 * khởi tạo qua Spring và dùng tới các khai báo này, nên kéo thêm phụ thuộc vào đây
 * dễ tạo vòng khi dựng EntityManagerFactory.
 */
public interface ChannelConfigPolicy {

    ChannelType type();

    /** Mã hoá khi lưu xuống DB, che khi trả ra ngoài. */
    Set<String> secretKeys();

    /** Chỉ hệ thống được ghi, client gửi lên thì bị bỏ. */
    Set<String> systemOnlyKeys();

    /** Không bao giờ trả ra ngoài service. */
    Set<String> hiddenKeys();
}
