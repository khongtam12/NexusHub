package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.client.ChannelDiagnosticsClient;
import iuh.fit.workspaceservice.client.MailboxDiagnosticsClient;
import iuh.fit.workspaceservice.dto.internal.ChannelDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.internal.MailboxDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.response.AdminGlobalDiagnosticsItem;
import iuh.fit.workspaceservice.dto.response.AdminGlobalDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantDiagnosticsResponse;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminTenantDiagnosticsService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Duration TOKEN_EXPIRY_WARNING_WINDOW = Duration.ofHours(24);

    private final TenantRepository tenantRepository;
    private final ChannelDiagnosticsClient channelDiagnosticsClient;
    private final MailboxDiagnosticsClient mailboxDiagnosticsClient;

    private final ExecutorService diagnosticsExecutor = Executors.newFixedThreadPool(8);

    @PreDestroy
    void shutdownExecutor() {
        diagnosticsExecutor.shutdown();
    }

    public AdminTenantDiagnosticsResponse diagnostics(String tenantId) {
        if (!tenantRepository.existsById(tenantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found");
        }
        return fetchTenantDiagnostics(tenantId);
    }

    public AdminGlobalDiagnosticsResponse globalDiagnostics(
            String query,
            String type,
            String provider,
            boolean issuesOnly,
            int page,
            int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        List<Tenant> activeTenants = tenantRepository.findAll(
                (root, cq, cb) -> cb.equal(root.get("status"), TenantStatus.ACTIVE),
                Sort.by(Sort.Order.asc("name")));

        Instant now = Instant.now();
        AtomicInteger partialFailures = new AtomicInteger(0);

        List<CompletableFuture<List<AdminGlobalDiagnosticsItem>>> futures = activeTenants.stream()
                .map(tenant -> CompletableFuture.supplyAsync(() -> {
                    AdminTenantDiagnosticsResponse diag = fetchTenantDiagnostics(tenant.getId());
                    if (diag.channelsUnavailable() || diag.mailboxesUnavailable()) {
                        partialFailures.incrementAndGet();
                    }
                    return mapTenantItems(tenant, diag, now);
                }, diagnosticsExecutor))
                .toList();

        List<AdminGlobalDiagnosticsItem> allItems = new ArrayList<>();
        for (CompletableFuture<List<AdminGlobalDiagnosticsItem>> future : futures) {
            try {
                allItems.addAll(future.join());
            } catch (Exception e) {
                partialFailures.incrementAndGet();
                log.warn("Lỗi tổng hợp chẩn đoán kênh: {}", e.getMessage());
            }
        }

        long totalConnections = allItems.size();
        long issueCount = allItems.stream().filter(AdminGlobalDiagnosticsItem::hasIssue).count();
        long totalChannels = allItems.stream().filter(i -> "CHANNEL".equals(i.type())).count();
        long activeChannels = allItems.stream()
                .filter(i -> "CHANNEL".equals(i.type()) && "ACTIVE".equals(i.status()))
                .count();
        long totalMailboxes = allItems.stream().filter(i -> "MAILBOX".equals(i.type())).count();
        long connectedMailboxes = allItems.stream()
                .filter(i -> "MAILBOX".equals(i.type()) && "CONNECTED".equals(i.status()))
                .count();

        TreeSet<String> providerSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (AdminGlobalDiagnosticsItem item : allItems) {
            if (item.provider() != null && !item.provider().isBlank()) {
                providerSet.add(item.provider());
            }
        }

        String normalizedQuery = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        String normalizedType = type != null ? type.trim().toUpperCase(Locale.ROOT) : "";
        String normalizedProvider = provider != null ? provider.trim().toLowerCase(Locale.ROOT) : "";

        List<AdminGlobalDiagnosticsItem> filtered = allItems.stream()
                .filter(item -> normalizedType.isEmpty() || normalizedType.equalsIgnoreCase(item.type()))
                .filter(item -> normalizedProvider.isEmpty()
                        || (item.provider() != null && item.provider().toLowerCase(Locale.ROOT).equals(normalizedProvider)))
                .filter(item -> !issuesOnly || item.hasIssue())
                .filter(item -> normalizedQuery.isEmpty() || matchesQuery(item, normalizedQuery))
                .sorted(Comparator
                        .comparingInt(AdminTenantDiagnosticsService::severityRank)
                        .thenComparing(AdminGlobalDiagnosticsItem::tenantName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(AdminGlobalDiagnosticsItem::type)
                        .thenComparing(i -> i.name() != null ? i.name() : "", String.CASE_INSENSITIVE_ORDER))
                .toList();

        long totalElements = filtered.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        int fromIndex = Math.min(safePage * safeSize, filtered.size());
        int toIndex = Math.min(fromIndex + safeSize, filtered.size());
        List<AdminGlobalDiagnosticsItem> pageItems = filtered.subList(fromIndex, toIndex);

        return new AdminGlobalDiagnosticsResponse(
                pageItems,
                safePage,
                safeSize,
                totalElements,
                totalPages,
                totalConnections,
                issueCount,
                totalChannels,
                activeChannels,
                totalMailboxes,
                connectedMailboxes,
                partialFailures.get(),
                new ArrayList<>(providerSet));
    }

    private AdminTenantDiagnosticsResponse fetchTenantDiagnostics(String tenantId) {
        List<ChannelDiagnosticsResponse> channels = List.of();
        boolean channelsUnavailable = false;
        try {
            List<ChannelDiagnosticsResponse> fetched = channelDiagnosticsClient.getChannels(tenantId);
            channels = fetched != null ? fetched : List.of();
        } catch (Exception e) {
            log.warn("Không lấy được tình trạng kênh của tenantId={} từ channel-service: {}",
                    tenantId, e.getMessage());
            channelsUnavailable = true;
        }

        List<MailboxDiagnosticsResponse> mailboxes = List.of();
        boolean mailboxesUnavailable = false;
        try {
            List<MailboxDiagnosticsResponse> fetched = mailboxDiagnosticsClient.getMailboxes(tenantId);
            mailboxes = fetched != null ? fetched : List.of();
        } catch (Exception e) {
            log.warn("Không lấy được tình trạng mailbox của tenantId={} từ notification-service: {}",
                    tenantId, e.getMessage());
            mailboxesUnavailable = true;
        }

        return new AdminTenantDiagnosticsResponse(channels, channelsUnavailable, mailboxes, mailboxesUnavailable);
    }

    private List<AdminGlobalDiagnosticsItem> mapTenantItems(
            Tenant tenant,
            AdminTenantDiagnosticsResponse diag,
            Instant now) {
        List<AdminGlobalDiagnosticsItem> items = new ArrayList<>();

        for (ChannelDiagnosticsResponse channel : diag.channels()) {
            if (channel.deletedAt() != null) {
                continue;
            }
            boolean hasError = channel.lastInboundError() != null && !channel.lastInboundError().isBlank();
            items.add(new AdminGlobalDiagnosticsItem(
                    channel.id(),
                    tenant.getId(),
                    tenant.getName(),
                    "CHANNEL",
                    channel.displayName() != null ? channel.displayName() : "—",
                    channel.channelType(),
                    channel.active() ? "ACTIVE" : "INACTIVE",
                    hasError,
                    hasError ? "ERROR" : null,
                    hasError ? channel.lastInboundError() : null,
                    hasError ? channel.lastInboundErrorAt() : null));
        }

        for (MailboxDiagnosticsResponse mailbox : diag.mailboxes()) {
            String inbound = mailbox.inboundProvider() != null ? mailbox.inboundProvider() : mailbox.provider();
            String outbound = mailbox.outboundProvider();
            String providerLabel = outbound != null && !outbound.equals(inbound)
                    ? inbound + " → " + outbound
                    : inbound;

            Instant tokenExp = mailbox.tokenExpiresAt() != null
                    ? mailbox.tokenExpiresAt().toInstant(ZoneOffset.UTC)
                    : null;
            boolean disconnected = !"CONNECTED".equalsIgnoreCase(mailbox.status());
            boolean expired = tokenExp != null && !tokenExp.isAfter(now);
            boolean expiringSoon = tokenExp != null && !expired
                    && !tokenExp.isAfter(now.plus(TOKEN_EXPIRY_WARNING_WINDOW));

            boolean hasIssue = disconnected || expired || expiringSoon;
            String severity = null;
            String issueMessage = null;
            Instant issueAt = null;

            if (expired) {
                severity = "ERROR";
                issueMessage = "Token xác thực email đã hết hạn";
                issueAt = tokenExp;
            } else if (disconnected) {
                severity = "ERROR";
                issueMessage = "Hộp thư đang mất kết nối";
            } else if (expiringSoon) {
                severity = "WARNING";
                issueMessage = "Token xác thực email sắp hết hạn";
                issueAt = tokenExp;
            }

            items.add(new AdminGlobalDiagnosticsItem(
                    mailbox.id(),
                    tenant.getId(),
                    tenant.getName(),
                    "MAILBOX",
                    mailbox.mailboxEmail() != null ? mailbox.mailboxEmail() : "—",
                    providerLabel,
                    mailbox.status(),
                    hasIssue,
                    severity,
                    issueMessage,
                    issueAt));
        }

        return items;
    }

    private static int severityRank(AdminGlobalDiagnosticsItem item) {
        if ("ERROR".equals(item.issueSeverity())) {
            return 0;
        }
        if ("WARNING".equals(item.issueSeverity())) {
            return 1;
        }
        return 2;
    }

    private static boolean matchesQuery(AdminGlobalDiagnosticsItem item, String query) {
        return containsIgnoreCase(item.tenantName(), query)
                || containsIgnoreCase(item.name(), query)
                || containsIgnoreCase(item.provider(), query)
                || containsIgnoreCase(item.issueMessage(), query);
    }

    private static boolean containsIgnoreCase(String value, String lowerQuery) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }
}
