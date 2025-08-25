package com.demo.keyvaultencryption

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.util.Base64

@RestController
class TestController(private val dekService: Service) {



    @GetMapping("/test")
    fun test() : String {
        val dek = dekService.getDek()
        return Base64.getEncoder().encodeToString(dek)
    }
}