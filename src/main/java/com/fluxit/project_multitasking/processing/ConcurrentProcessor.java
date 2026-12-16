package com.fluxit.project_multitasking.processing;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import com.fluxit.project_multitasking.dto.CustomerSearchCriteria;
import com.fluxit.project_multitasking.model.Customer;

public class ConcurrentProcessor {

    private final int threadCount;

    public ConcurrentProcessor(int threadCount) {
        if (threadCount < 1) {
            throw new IllegalArgumentException("La cantidad de hilos debe ser mayor que cero");
        }

        this.threadCount = threadCount;
    }

    public Map<String, Long> groupByCountry(List<Customer> customers) throws InterruptedException, ExecutionException {

        if (customers.isEmpty()) {
            return Map.of();
        }

        int taskCount = Math.min(threadCount, customers.size());
        int chunkSize = (customers.size() + taskCount - 1) / taskCount;

        List<Future<Map<String, Long>>> futures = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(taskCount)) {

            for (int i = 0; i < taskCount; i++) {
                int start = i * chunkSize;
                int end = Math.min(start + chunkSize, customers.size());

                if (start >= end) {
                    break;
                }

                List<Customer> chunk = customers.subList(start, end);

                //aqui llamamos implicitamente al metodo Callable().
                Future<Map<String, Long>> future = executor.submit(() -> countCountries(chunk));

                futures.add(future);
            }

            Map<String, Long> result = new HashMap<>();

            for (Future<Map<String, Long>> future : futures) {
                Map<String, Long> partialResult = future.get();

                partialResult.forEach((country, count) -> result.merge(country, count, Long::sum));
            }

            return result;
        }
    }

    private Map<String, Long> countCountries(List<Customer> customers) {
        Map<String, Long> result = new HashMap<>();

        for (Customer customer : customers) {
            String country = customer.country();

            if (country == null || country.isBlank()) {
                country = "Desconocido";
            } else {
                country = country.trim();
            }

            result.merge(country, 1L, Long::sum);
        }

        return result;
    }


    public Map<String, Long> topCountries(Map<String, Long> countryCounts, int limit) {

        if (limit < 1) {
            throw new IllegalArgumentException("El límite debe ser mayor que cero");
        }

        /*
            parallelStream(): no crea necesariamente un hilo nuevo por cada elemento.
            Java divide el trabajo en tareas más pequeñas y las distribuye entre los hilos disponibles.
            */

        return countryCounts.entrySet()
                            .parallelStream()
                            .sorted(
                                Map.Entry.<String, Long>comparingByValue()
                                         .reversed()
                                         .thenComparing(Map.Entry.comparingByKey())
                            )
                            .limit(limit)
                            .collect(
                                java.util.stream.Collectors.toMap(
                                    Map.Entry::getKey,
                                    Map.Entry::getValue,
                                    (a, b) -> a,
                                    java.util.LinkedHashMap::new) // conserva el orden de inserción, con HashMap no tenemos garantizado el orden de iteracion.
                            );
        /*
        * Hay un detalle importante: sorted() es una operación con estado y necesita conocer los elementos que debe ordenar.
        * No puede simplemente ordenar cada elemento de forma independiente y devolver el top global sin coordinar los resultados.
        * Por eso, aunque usemos parallelStream(), no significa que toda la operación se ejecute de manera independiente en cada hilo.
        * */
    }

    public Map<YearMonth, Long> groupBySubscriptionMonth(List<Customer> customers) throws InterruptedException, ExecutionException {

        if (customers.isEmpty()) {
            return Map.of();
        }

        int taskCount = Math.min(threadCount, customers.size());

        int chunkSize = (customers.size() + taskCount - 1) / taskCount;

        List<Future<Map<YearMonth, Long>>> futures = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(taskCount)) {

            for (int i = 0; i < taskCount; i++) {
                int start = i * chunkSize;
                int end = Math.min(start + chunkSize, customers.size());

                if (start >= end) {
                    break;
                }

                List<Customer> chunk = customers.subList(start, end);

                Future<Map<YearMonth, Long>> future = executor.submit(() -> countSubscriptionMonths(chunk));

                futures.add(future);
            }

            Map<YearMonth, Long> result = new HashMap<>();

            for (Future<Map<YearMonth, Long>> future : futures) {
                Map<YearMonth, Long> partialResult = future.get();

                partialResult.forEach((yearMonth, count) -> result.merge(yearMonth, count, Long::sum));
            }

            return result;
        }
    }

    private Map<YearMonth, Long> countSubscriptionMonths(List<Customer> customers) {
        Map<YearMonth, Long> result = new HashMap<>();

        for (Customer customer : customers) {
            if (customer.subscriptionDate() == null) {
                continue;
            }

            YearMonth yearMonth = YearMonth.from(customer.subscriptionDate());

            result.merge(yearMonth, 1L, Long::sum);
        }

        return result;
    }

    public List<Customer> searchCustomers(List<Customer> customers, CustomerSearchCriteria criteria) throws InterruptedException, ExecutionException {

        if (customers.isEmpty()) {
            return List.of();
        }

        int taskCount = Math.min(threadCount, customers.size());

        int chunkSize = (customers.size() + taskCount - 1) / taskCount;

        List<Future<List<Customer>>> futures = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(taskCount)) {

            for (int i = 0; i < taskCount; i++) {
                int start = i * chunkSize;
                int end = Math.min(start + chunkSize, customers.size());

                if (start >= end) {
                    break;
                }

                List<Customer> chunk = customers.subList(start, end);

                Future<List<Customer>> future = executor.submit(() -> searchChunk(chunk, criteria));

                futures.add(future);
            }

            List<Customer> result = new ArrayList<>();

            for (Future<List<Customer>> future : futures) {
                result.addAll(future.get());
            }

            return result;
        }
    }

    private List<Customer> searchChunk(List<Customer> customers, CustomerSearchCriteria criteria) {

        return customers.stream().filter(customer -> matches(customer, criteria)).toList();

    }

    private boolean matches(Customer customer, CustomerSearchCriteria criteria) {
        return matchesText(customer.customerId(), criteria.customerId()) && matchesText(customer.firstName(), criteria.firstName()) && matchesText(
            customer.lastName(), criteria.lastName()) && matchesText(customer.company(), criteria.company()) && matchesText(customer.city(),
                                                                                                                            criteria.city())
               && matchesText(customer.country(), criteria.country()) && matchesText(customer.email(), criteria.email());
    }

    private boolean matchesText(String value, String filter) {
        if (filter == null || filter.isBlank()) {
            return true;
        }

        return value != null && value.toLowerCase().contains(filter.trim().toLowerCase());
    }

}
