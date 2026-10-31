package com.relic.identity;

import java.util.Optional;
import java.util.UUID;

/** Contract nội bộ để Notification tìm email người nhận, không đọc bảng Identity trực tiếp. */
public interface IdentityEmailDirectory { Optional<String> activeEmail(UUID userId); }
