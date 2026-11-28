package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class BillingCatalogSeeder implements ApplicationRunner {
        private final SubscriptionPlanRepository planRepository;
        private final PlanVersionRepository versionRepository;
        private final FeatureDefinitionRepository featureRepository;
        private final PlanFeatureGrantRepository featureGrantRepository;
        private final QuotaDefinitionRepository quotaRepository;
        private final PlanQuotaLimitRepository quotaLimitRepository;

        private static final java.util.Set<String> OBSOLETE_FEATURES = java.util.Set.of(
                        "WORKFLOWS_PRIVATE_HC", "SSO_HIPAA");

        private static final Map<String, Definition> FEATURES = Map.ofEntries(
                        Map.entry("CORE_INBOX", new Definition("Team inbox", "conversation-service")),
                        Map.entry("FIN_AI_AGENT", new Definition("Fin AI Agent", "ai-service")),
                        Map.entry("KNOWLEDGE_BASE", new Definition("Knowledge base", "knowledge-service")),
                        Map.entry("PUBLIC_HELP_CENTER", new Definition("Public help center", "knowledge-service")),
                        Map.entry("REPORTING", new Definition("Reports", "conversation-service")),
                        Map.entry("OUTBOUND", new Definition("Outbound messaging", "conversation-service")),
                        Map.entry("CONTACT_MANAGEMENT", new Definition("Contacts and companies", "contact-service")),
                        Map.entry("MULTIPLE_TEAM_INBOXES",
                                        new Definition("Multiple team inboxes", "conversation-service")),
                        Map.entry("ROUND_ROBIN_ASSIGNMENT",
                                        new Definition("Round robin assignment", "conversation-service")),
                        Map.entry("BALANCED_ASSIGNMENT", new Definition("Balanced assignment", "conversation-service")),
                        Map.entry("OFFICE_HOURS", new Definition("Office hours", "conversation-service")),
                        Map.entry("ASSIGNMENT_LIMITS", new Definition("Assignment limits", "conversation-service")),
                        Map.entry("SKILL_BASED_ROUTING", new Definition("Skill based routing", "conversation-service")),
                        Map.entry("SLA_POLICIES", new Definition("SLA policies", "conversation-service")),
                        Map.entry("MULTIBRAND", new Definition("Multiple brands", "workspace-service")));

        private static final Map<String, QuotaSeed> QUOTAS = Map.ofEntries(
                        Map.entry("MAX_AGENTS", new QuotaSeed("Active teammates", "AGENTS", "membership-service")),
                        Map.entry("MAX_CHANNELS", new QuotaSeed("Connected channels", "CHANNELS", "channel-service")),
                        Map.entry("MAX_TEAM_INBOXES", new QuotaSeed("Team inboxes", "INBOXES", "conversation-service")),
                        Map.entry("MAX_BRANDS", new QuotaSeed("Brands", "BRANDS", "workspace-service")),
                        Map.entry("MAX_KB_SIZE_MB", new QuotaSeed("Knowledge size", "MB", "knowledge-service")));

        @Override
        @Transactional
        public void run(ApplicationArguments args) {
                Map<String, FeatureDefinition> features = new LinkedHashMap<>();
                FEATURES.forEach((key, definition) -> features.put(key,
                                featureRepository.findByFeatureKey(key).orElseGet(() -> featureRepository.save(
                                                FeatureDefinition.builder().featureKey(key)
                                                                .displayName(definition.name())
                                                                .owningService(definition.owner()).active(true)
                                                                .build()))));

                Map<String, QuotaDefinition> quotas = new LinkedHashMap<>();
                QUOTAS.forEach((key, definition) -> quotas.put(key,
                                quotaRepository.findByQuotaKey(key).orElseGet(() -> quotaRepository.save(
                                                QuotaDefinition.builder().quotaKey(key).displayName(definition.name())
                                                                .unit(definition.unit())
                                                                .owningService(definition.owner()).build()))));

                seedPlan("ESSENTIAL", "Essential", "Core support tools for small teams getting started.", 10,
                                Map.ofEntries(Map.entry("CORE_INBOX", true), Map.entry("FIN_AI_AGENT", true),
                                                Map.entry("KNOWLEDGE_BASE", true),
                                                Map.entry("PUBLIC_HELP_CENTER", true),
                                                Map.entry("CONTACT_MANAGEMENT", true)),
                                Map.of("MAX_AGENTS", 5L, "MAX_CHANNELS", 3L,
                                                "MAX_TEAM_INBOXES", 1L, "MAX_BRANDS", 1L, "MAX_KB_SIZE_MB", 100L),
                                features, quotas);

                seedPlan("ADVANCED", "Advanced", "Automation and routing for growing support operations.", 20,
                                Map.ofEntries(Map.entry("CORE_INBOX", true), Map.entry("FIN_AI_AGENT", true),
                                                Map.entry("KNOWLEDGE_BASE", true),
                                                Map.entry("PUBLIC_HELP_CENTER", true),
                                                Map.entry("REPORTING", true), Map.entry("OUTBOUND", true),
                                                Map.entry("CONTACT_MANAGEMENT", true),
                                                Map.entry("MULTIPLE_TEAM_INBOXES", true),
                                                Map.entry("ROUND_ROBIN_ASSIGNMENT", true),
                                                Map.entry("BALANCED_ASSIGNMENT", true), Map.entry("OFFICE_HOURS", true),
                                                Map.entry("ASSIGNMENT_LIMITS", true)),
                                Map.of("MAX_AGENTS", 25L, "MAX_CHANNELS", 10L,
                                                "MAX_TEAM_INBOXES", 10L, "MAX_BRANDS", 1L, "MAX_KB_SIZE_MB", 1000L),
                                features, quotas);

                seedPlan("EXPERT", "Expert", "Advanced routing, governance and scale for larger organizations.", 30,
                                FEATURES.keySet().stream().collect(java.util.stream.Collectors.toMap(
                                                key -> key, key -> true)),
                                Map.of("MAX_AGENTS", 100L, "MAX_CHANNELS", 50L,
                                                "MAX_TEAM_INBOXES", Long.MAX_VALUE, "MAX_BRANDS", Long.MAX_VALUE,
                                                "MAX_KB_SIZE_MB", 10000L),
                                features, quotas);

                OBSOLETE_FEATURES.forEach(key -> featureRepository.findByFeatureKey(key).ifPresent(f -> {
                        if (f.isActive()) {
                                f.setActive(false);
                                featureRepository.save(f);
                        }
                }));
        }

        private void seedPlan(String code, String name, String description, int rank, Map<String, Boolean> grants,
                        Map<String, Long> limits, Map<String, FeatureDefinition> features,
                        Map<String, QuotaDefinition> quotas) {
                var existing = planRepository.findByCodeIgnoreCase(code);
                SubscriptionPlan plan;
                PlanVersion version;
                if (existing.isPresent()) {
                        plan = existing.get();
                        if (plan.getDescription() == null || plan.getDescription().isBlank()) {
                                plan.setDescription(description);
                                planRepository.save(plan);
                        }
                        version = versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                                        code, PlanVersionStatus.PUBLISHED)
                                        .orElseGet(() -> versionRepository.save(PlanVersion.builder().plan(plan)
                                                        .versionNumber(1)
                                                        .status(PlanVersionStatus.PUBLISHED)
                                                        .effectiveFrom(LocalDateTime.now(ZoneOffset.UTC)).build()));
                } else {
                        plan = planRepository.save(SubscriptionPlan.builder()
                                        .code(code).name(name).description(description).tierRank(rank).active(true)
                                        .build());
                        version = versionRepository.save(PlanVersion.builder().plan(plan).versionNumber(1)
                                        .status(PlanVersionStatus.PUBLISHED)
                                        .effectiveFrom(LocalDateTime.now(ZoneOffset.UTC)).build());

                }

                syncFeatureGrants(version, grants, features);
                syncQuotaLimits(version, limits, quotas);
        }

        private void syncFeatureGrants(PlanVersion version, Map<String, Boolean> grants,
                        Map<String, FeatureDefinition> features) {
                var existingGrants = featureGrantRepository.findByPlanVersionId(version.getId());
                var obsoleteGrants = existingGrants.stream()
                                .filter(grant -> OBSOLETE_FEATURES.contains(grant.getFeature().getFeatureKey()))
                                .toList();
                if (!obsoleteGrants.isEmpty()) {
                        featureGrantRepository.deleteAll(obsoleteGrants);
                }

                var currentByKey = existingGrants.stream()
                                .filter(grant -> !obsoleteGrants.contains(grant))
                                .collect(java.util.stream.Collectors.toMap(
                                                grant -> grant.getFeature().getFeatureKey(), grant -> grant));

                FEATURES.keySet().forEach(key -> {
                        if (currentByKey.containsKey(key)) {
                                return;
                        }
                        featureGrantRepository.save(PlanFeatureGrant.builder()
                                        .planVersion(version)
                                        .feature(features.get(key))
                                        .enabled(grants.getOrDefault(key, false))
                                        .build());
                });
        }

        private void syncQuotaLimits(PlanVersion version, Map<String, Long> limits,
                        Map<String, QuotaDefinition> quotas) {
                var existingLimits = quotaLimitRepository.findByPlanVersionId(version.getId());
                var obsoleteLimits = existingLimits.stream()
                                .filter(limit -> "MAX_FULL_MEMBERS".equals(limit.getQuota().getQuotaKey())
                                                || "MAX_LIMITED_MEMBERS".equals(limit.getQuota().getQuotaKey()))
                                .toList();
                quotaLimitRepository.deleteAll(obsoleteLimits);

                var currentByKey = existingLimits.stream()
                                .filter(limit -> !obsoleteLimits.contains(limit))
                                .collect(java.util.stream.Collectors.toMap(
                                                limit -> limit.getQuota().getQuotaKey(), limit -> limit));
                limits.forEach((key, value) -> {
                        if (currentByKey.containsKey(key)) {
                                return;
                        }
                        quotaLimitRepository.save(PlanQuotaLimit.builder()
                                        .planVersion(version).quota(quotas.get(key))
                                        .unlimited(value == Long.MAX_VALUE)
                                        .limitValue(value == Long.MAX_VALUE ? null : value)
                                        .build());
                });
        }

        private record Definition(String name, String owner) {
        }

        private record QuotaSeed(String name, String unit, String owner) {
        }
}
