package com.demo.keyvaultencryption

import org.springframework.stereotype.Service

@Service
class Service(private val dekProvider: DekProvider) {

    fun getDek() : ByteArray {
        return dekProvider.getDek()
    }
}