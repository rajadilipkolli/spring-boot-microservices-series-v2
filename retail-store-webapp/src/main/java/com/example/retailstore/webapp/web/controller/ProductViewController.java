package com.example.retailstore.webapp.web.controller;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class ProductViewController {

    @GetMapping("/")
    String index(Authentication authentication) {
        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return "redirect:/products";
        }
        return "redirect:/login";
    }

    @GetMapping("/products")
    String showProductsPage(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("pageNo", page);
        return "products";
    }
}
