package com.demo.keyvaultencryption

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class KeyVaultEncryptionApplication

fun main(args: Array<String>) {
    runApplication<KeyVaultEncryptionApplication>(*args)
}
