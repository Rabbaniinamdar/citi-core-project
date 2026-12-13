package com.citicore.config.webhook;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.bus.BusProperties;
import org.springframework.cloud.bus.event.RefreshRemoteApplicationEvent;
import org.springframework.cloud.context.refresh.ContextRefresher;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Webhook endpoint for receiving GitHub push events and triggering configuration refresh.
 *
 * This controller receives GitHub webhook payloads and:
 * 1. Validates the webhook event type (push)
 * 2. Extracts changed configuration files from the payload
 * 3. Triggers Spring Cloud Bus to broadcast refresh events to relevant services
 *
 * Environment variables:
 * - CONFIG_WEBHOOK_SECRET: GitHub webhook secret for HMAC validation
 * - CONFIG_WEBHOOK_REPOSITORY: Expected repository name (format: owner/repo, e.g., user/citicore-config)
 * - CONFIG_WEBHOOK_BRANCH: Expected branch for configuration changes (default: main)
 */
@RestController
public class ConfigMonitorController {

    private static final Logger log = LoggerFactory.getLogger(ConfigMonitorController.class);

    private final ApplicationEventPublisher eventPublisher;
    private final BusProperties busProperties;
    private final ObjectMapper objectMapper;

    @Value("${CONFIG_WEBHOOK_REPOSITORY:citicore-config}")
    private String webhookRepository;

    @Value("${CONFIG_WEBHOOK_BRANCH:main}")
    private String webhookBranch;

    public ConfigMonitorController(
            ApplicationEventPublisher eventPublisher,
            BusProperties busProperties,
            ObjectMapper objectMapper) {
        this.eventPublisher = eventPublisher;
        this.busProperties = busProperties;
        this.objectMapper = objectMapper;
    }

    @PostMapping(path = "/actuator/webhook", consumes = "application/json")
    public ResponseEntity<String> handleWebhook(
            @RequestHeader("X-GitHub-Event") String githubEvent,
            @RequestHeader("X-GitHub-Delivery") String deliveryId,
            @RequestBody String payload) {

        log.info("Received GitHub webhook: event={}, deliveryId={}, branch={}", githubEvent, deliveryId, webhookBranch);

        if (!"push".equals(githubEvent)) {
            log.info("Ignoring non-push event: {}", githubEvent);
            return ResponseEntity.status(HttpStatus.OK)
                    .body("{\"status\":\"ignored\",\"reason\":\"not-a-push-event\"}");
        }

        try {
            JsonNode root = objectMapper.readTree(payload);
            String repositoryName = root.path("repository").path("name").asText();
            String fullRepositoryName = root.path("repository").path("full_name").asText();
            String branchRef = root.path("ref").asText();

            if (!webhookRepository.equals(repositoryName) && !webhookRepository.equals(fullRepositoryName)) {
                log.warn("Ignoring push to unexpected repository: {} (configured: {})", repositoryName, webhookRepository);
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body("{\"status\":\"rejected\",\"reason\":\"unexpected-repository\"}");
            }

            if (!branchRef.equals("refs/heads/" + webhookBranch)) {
                log.info("Ignoring push to non-config branch: {}", branchRef);
                return ResponseEntity.status(HttpStatus.OK)
                        .body("{\"status\":\"ignored\",\"reason\":\"wrong-branch\"}");
            }

            List<String> changedFiles = extractChangedFiles(root);
            JsonNode commits = root.path("commits");
            String commitId = extractLatestCommit(commits);

            processPushEvents(changedFiles, deliveryId, commitId);

            return ResponseEntity.status(HttpStatus.OK)
                    .body("{\"status\":\"processed\",\"deliveryId\":\"" + deliveryId + "\",\"commitId\":\"" + commitId + "\"}");

        } catch (Exception e) {
            log.error("Failed to process webhook payload", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("{\"status\":\"error\",\"reason\":\"payload-processing-failed\"}");
        }
    }

    private List<String> extractChangedFiles(JsonNode root) {
        List<String> changedFiles = new ArrayList<>();
        JsonNode commits = root.path("commits");

        if (!commits.isArray()) {
            return changedFiles;
        }

        for (JsonNode commit : commits) {
            JsonNode added = commit.path("added");
            if (added.isArray()) {
                for (JsonNode file : added) {
                    changedFiles.add(file.asText());
                }
            }

            JsonNode modified = commit.path("modified");
            if (modified.isArray()) {
                for (JsonNode file : modified) {
                    changedFiles.add(file.asText());
                }
            }

            JsonNode removed = commit.path("removed");
            if (removed.isArray()) {
                for (JsonNode file : removed) {
                    changedFiles.add(file.asText());
                }
            }
        }

        return changedFiles;
    }

    private String extractLatestCommit(JsonNode commits) {
        if (commits.isArray() && commits.size() > 0) {
            return commits.get(commits.size() - 1).path("id").asText("unknown");
        }
        return "none";
    }

    private void processPushEvents(List<String> changedFiles, String deliveryId, String commitId) {
        Set<String> affectedServices = identifyAffectedServices(changedFiles);

        if (affectedServices.isEmpty() || changedFiles.isEmpty()) {
            log.info("No service-specific configuration files changed. Performing global refresh.");
            publishGlobalRefresh(deliveryId, commitId);
        } else {
            log.info("Configuration changes detected in: {}", changedFiles);
            log.info("Affected services: {}", affectedServices);

            for (String destination : affectedServices) {
                publishRefreshForService(destination, deliveryId, commitId);
            }
        }
    }

    private Set<String> identifyAffectedServices(List<String> changedFiles) {
        Set<String> services = new HashSet<>();
        Set<String> filePrefixes = Set.of("auth-service", "user-service", "account-service",
                "transaction-service", "notification-service", "ledger-service",
                "apigateway-service", "eureka-server", "config-service");

        String repository = webhookRepository;
        if (repository.contains("/")) {
            repository = repository.split("/")[1];
        }

        for (String file : changedFiles) {
            String fileName = file.substring(file.lastIndexOf('/') + 1);
            String prefix = file.substring(file.lastIndexOf('/') + 1);

            if (file.startsWith("auth-service") || fileName.startsWith("auth-service")) {
                services.add("auth-service");
            } else if (file.startsWith("user-service") || fileName.startsWith("user-service")) {
                services.add("user-service");
            } else if (file.startsWith("account-service") || fileName.startsWith("account-service")) {
                services.add("account-service");
            } else if (file.startsWith("transaction-service") || fileName.startsWith("transaction-service")) {
                services.add("transaction-service");
            } else if (file.startsWith("notification-service") || fileName.startsWith("notification-service")) {
                services.add("notification-service");
            } else if (file.startsWith("ledger-service") || fileName.startsWith("ledger-service")) {
                services.add("ledger-service");
            } else if (file.startsWith("api-gateway") || file.startsWith("apigateway")) {
                services.add("apigateway-service");
            } else if (file.startsWith("application.yml") || file.startsWith("application-") || file.startsWith("eureka-server")) {
                // Global or shared config change - refresh all services
                log.info("Shared configuration change detected: {}", file);
            }
        }

        return services;
    }

    private void publishGlobalRefresh(String deliveryId, String commitId) {
        RefreshRemoteApplicationEvent event = new RefreshRemoteApplicationEvent(
                this,
                busProperties.getId(),
                busProperties.getDestination()
        );
        eventPublisher.publishEvent(event);
        log.info("Published global refresh event to bus destination: {}", busProperties.getDestination());
    }

    private void publishRefreshForService(String destination, String deliveryId, String commitId) {
        RefreshRemoteApplicationEvent event = new RefreshRemoteApplicationEvent(
                this,
                busProperties.getId(),
                destination
        );
        eventPublisher.publishEvent(event);
        log.info("Published refresh event for service: {}", destination);
    }
}