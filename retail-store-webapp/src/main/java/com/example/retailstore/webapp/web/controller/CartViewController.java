package com.example.retailstore.webapp.web.controller;

import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.clients.customer.CustomerServiceClient;
import com.example.retailstore.webapp.services.SecurityHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.client.HttpClientErrorException;

@Controller
public class CartViewController {

    private static final Logger log = LoggerFactory.getLogger(CartViewController.class);

    private final CustomerServiceClient customerServiceClient;
    private final SecurityHelper securityHelper;

    public CartViewController(CustomerServiceClient customerServiceClient, SecurityHelper securityHelper) {
        this.customerServiceClient = customerServiceClient;
        this.securityHelper = securityHelper;
    }

    @GetMapping("/cart")
    public String cart(Model model) {
        String email = securityHelper.getLoggedInUserEmail();
        try {
            CustomerResponse customer = customerServiceClient.getCustomerByEmail(email);
            model.addAttribute("customer", customer);
        } catch (HttpClientErrorException.NotFound e) {
            log.info("No customer profile found for the current checkout user.");
        }
        return "cart";
    }
}
