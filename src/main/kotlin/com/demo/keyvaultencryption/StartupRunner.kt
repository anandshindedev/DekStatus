package com.demo.keyvaultencryption

import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

@Component
class StartupRunner(private val dekProvider: DekProvider) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    fun onReady() {
        log.info("Application ready — loading DEK")
        val ok = dekProvider.refreshDek()
        if (!ok) {
            log.error("Initial DEK load failed. Application may not function until DEK is available.")
        }
    }
}