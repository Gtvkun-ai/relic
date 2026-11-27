package com.relicworker.notification.application;
import java.util.UUID;
import java.util.Optional;
public interface IdentityEmailDirectory { Optional<String> activeEmail(UUID id); }
