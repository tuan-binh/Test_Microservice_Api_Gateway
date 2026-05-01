package com.example.apigateway.configs;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

import java.util.List;

import static org.springframework.cloud.gateway.server.mvc.filter.LoadBalancerFilterFunctions.lb;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.cloud.gateway.server.mvc.predicate.GatewayRequestPredicates.path;
import static org.springframework.cloud.gateway.server.mvc.filter.FilterFunctions.stripPrefix; // Thêm import này

@Slf4j
@Configuration
public class DynamicGatewayConfig {

    @Bean
    public RouterFunction<ServerResponse> discoveryClientRoutes(DiscoveryClient discoveryClient) {
        // 1. Lấy danh sách tất cả các Service ID đang đăng ký trên Eureka
        List<String> services = discoveryClient.getServices();

        // Khởi tạo một RouterFunction trống
        RouterFunction<ServerResponse> combinedRoutes = null;

        for (String serviceId : services) {
            // Loại bỏ chính nó (Gateway) khỏi danh sách định tuyến nếu cần
            if (serviceId.equalsIgnoreCase("api-gateway")) continue;

            // 2. Với mỗi serviceId (vd: service-product), tạo route: /service-product/** -> lb://service-product
            RouterFunction<ServerResponse> serviceRoute = route(serviceId + "_route")
                    .route(path("/" + serviceId.toLowerCase() + "/**"), http())
                    .filter(lb(serviceId))
                    .filter(stripPrefix(1)) // QUAN TRỌNG: Bỏ đi 1 phần đầu tiên của URL (chính là tên service)
                    .filter(loggingFilter())
                    .build();

            // 3. Cộng dồn các tuyến đường lại
            if (combinedRoutes == null) {
                combinedRoutes = serviceRoute;
            } else {
                combinedRoutes = combinedRoutes.and(serviceRoute);
            }
        }

        return combinedRoutes;
    }

    public static HandlerFilterFunction<ServerResponse, ServerResponse> loggingFilter() {
        return (request, next) -> {
            // --- LOGIC TRƯỚC (PRE FILTER) ---
            long startTime = System.currentTimeMillis();
            log.info("==> [PRE] Request: {} {} | Remote Address: {}",
                    request.method(), request.uri(), request.remoteAddress().orElse(null));

            // Chuyển tiếp request sang service tiếp theo hoặc đích đến
            ServerResponse response = next.handle(request);

            // --- LOGIC SAU (POST FILTER) ---
            long duration = System.currentTimeMillis() - startTime;
            log.info("<== [POST] Response Status: {} | Duration: {}ms",
                    response.statusCode(), duration);

            return response;
        };
    }

}