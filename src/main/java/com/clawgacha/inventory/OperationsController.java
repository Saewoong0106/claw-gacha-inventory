package com.clawgacha.inventory;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class OperationsController {
    @GetMapping("/")
    String home() {
        return "home";
    }

    @GetMapping("/overview")
    String overview() {
        return "overview";
    }

    @GetMapping("/plays")
    String plays() {
        return "plays";
    }

    @GetMapping("/analytics")
    String analytics() {
        return "analytics";
    }
}
