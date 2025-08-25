package com.demo.keyvaultencryption

import com.azure.identity.DefaultAzureCredentialBuilder
import com.azure.messaging.servicebus.ServiceBusClientBuilder
import com.azure.messaging.servicebus.ServiceBusProcessorClient
import com.azure.messaging.servicebus.ServiceBusReceivedMessageContext
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

@Component
class ServiceBusListener(private val dekProvider: DekProvider) {

    private val log = LoggerFactory.getLogger(javaClass)
    private val mapper = jacksonObjectMapper()

    private val connectionString = System.getenv("SERVICE_BUS_CONNECTION_STRING") // local
    private val namespaceEndpoint = "kek-events-ns.servicebus.windows.net"
    private val topicName = System.getenv("SERVICE_BUS_TOPIC") ?: "kek-rotation"
    private val subscriptionName = System.getenv("SERVICE_BUS_SUBSCRIPTION") ?: "app-sub"
    private val miClientId = "5dadb95f-cba2-4f7c-94fe-4ae422de24e6"

    private var processorClient: ServiceBusProcessorClient? = null

    @PostConstruct
    fun start() {
        log.info("Starting Service Bus listener...")
        // Prefer connection string locally. For prod AAD, use DefaultAzureCredential with .credential(...)
        val builder = if (!connectionString.isNullOrBlank()) {
            ServiceBusClientBuilder()
                .connectionString(connectionString)
        } else {
            // Use AAD via DefaultAzureCredential (requires role assignment for identity)
            val credential = DefaultAzureCredentialBuilder().managedIdentityClientId(miClientId).build()
            ServiceBusClientBuilder()
                .credential(namespaceEndpoint, credential)
        }

        processorClient = builder
            .processor()
            .topicName(topicName)
            .subscriptionName(subscriptionName)
            .processMessage { context: ServiceBusReceivedMessageContext ->
                try {
                    val body = context.message.body.toString()
                    log.info("ServiceBus message received: $body")
                    handleEventGridEnvelope(body)
                } catch (ex: Exception) {
                    log.error("Error processing Service Bus message", ex)
                }
            }
            .processError { context ->
                log.error("ServiceBus error: ${context.exception.message}", context.exception)
            }
            .buildProcessorClient()

        processorClient?.start() ?: log.error("processorClient null")
    }

    @PreDestroy
    fun stop() {
        processorClient?.close()
    }

    private fun handleEventGridEnvelope(body: String) {
        try {
            // Event Grid may forward either a single event object or array; parse defensively
            val root = mapper.readTree(body)
            val eventsNode: JsonNode = if (root.isArray) root else mapper.createArrayNode().add(root)
            for (evt in eventsNode) {
                val eventType = evt.path("eventType").asText("")
                if (eventType.equals("Microsoft.KeyVault.SecretNewVersionCreated", ignoreCase = true)) {
                    log.info("Detected SecretNewVersionCreated — refreshing DEK")
                    val ok = dekProvider.refreshDek()
                    if (!ok) log.warn("DEK refresh failed after rotation event")
                } else {
                    log.debug("Ignoring event type: $eventType")
                }
            }
        } catch (ex: Exception) {
            log.error("Failed to parse Event Grid envelope: ${ex.message}", ex)
        }
    }
}