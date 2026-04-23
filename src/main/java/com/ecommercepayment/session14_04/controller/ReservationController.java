package com.ecommercepayment.session14_04.controller;

import com.ecommercepayment.session14_04.entity.Product;
import com.ecommercepayment.session14_04.entity.Reservation;
import com.ecommercepayment.session14_04.service.ReservationService;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @GetMapping("/")
    public String home(Model model) {
        List<Product> products = reservationService.getAllProducts();
        List<Reservation> reservations = reservationService.getAllReservations();

        model.addAttribute("products", products);
        model.addAttribute("reservations", reservations);
        return "index";
    }

    @PostMapping("/checkout")
    public String checkout(
        @RequestParam String customerName,
        @RequestParam List<Long> productIds,
        @RequestParam List<Integer> quantities,
        RedirectAttributes redirectAttributes
    ) {
        Reservation reservation = reservationService.checkout(customerName, productIds, quantities);
        redirectAttributes.addFlashAttribute("success", "Checkout thành công. Mã giữ chỗ: #" + reservation.getId());
        return "redirect:/";
    }

    @PostMapping("/reservations/{id}/pay")
    public String pay(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        reservationService.payReservation(id);
        redirectAttributes.addFlashAttribute("success", "Thanh toán thành công cho đơn #" + id);
        return "redirect:/";
    }

    @PostMapping("/reservations/{id}/cancel")
    public String cancel(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        reservationService.cancelReservation(id);
        redirectAttributes.addFlashAttribute("success", "Đã hủy đơn #" + id + " và hoàn kho.");
        return "redirect:/";
    }
}

