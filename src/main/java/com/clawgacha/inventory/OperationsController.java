package com.clawgacha.inventory;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class OperationsController {
    @GetMapping("/")
    String home() {
        return "home";
    }
}
