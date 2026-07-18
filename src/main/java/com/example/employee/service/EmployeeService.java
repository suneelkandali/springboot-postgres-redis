package com.example.employee.service;

import com.example.employee.entity.Employee;
import com.example.employee.exception.DatabaseConnectionException;
import com.example.employee.exception.EmployeeNotFoundException;
import com.example.employee.repository.EmployeeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
public class EmployeeService {

    private static final Logger log = LoggerFactory.getLogger(EmployeeService.class);
    private final EmployeeRepository repository;
    private final CacheManager cacheManager;

    public EmployeeService(EmployeeRepository repository, CacheManager cacheManager) {
        this.repository = repository;
        this.cacheManager = cacheManager;
    }

    public Employee saveEmployee(Employee employee) {
        try {
            return repository.save(employee);
        } catch (DataAccessException ex) {
            log.error("Postgres connectivity issue while saving employee", ex);
            throw new DatabaseConnectionException("Unable to save employee. Please check Postgres connectivity.", ex);
        }
    }

    // Checks Redis under cache named "employees" using "id" as key.
    // If found, returns it instantly. If not, queries Postgres and populates Redis.
    public Employee getEmployeeById(Long id) {
        log.info("Loading employee, checking Redis cache first for ID: {}", id);
        Cache cache = cacheManager.getCache("employees");
        if (cache != null) {
            try {
                Employee cached = cache.get(id, Employee.class);
                if (cached != null) {
                    log.info("Found employee {} in Redis cache", id);
                    return cached;
                }
            } catch (RuntimeException ex) {
                log.warn("Redis cache read failed for employee {}", id, ex);
            }
        }

        log.info("Redis cache miss for employee {}. Loading from Postgres.", id);
        try {
            Employee employee = repository.findById(id)
                    .orElseThrow(() -> new EmployeeNotFoundException(id));
            if (cache != null) {
                try {
                    cache.put(id, employee);
                } catch (RuntimeException ex) {
                    log.warn("Redis cache write failed for employee {}", id, ex);
                }
            }
            return employee;
        } catch (DataAccessException ex) {
            log.error("Postgres connectivity issue while retrieving employee {}", id, ex);
            if (cache != null) {
                try {
                    Employee cached = cache.get(id, Employee.class);
                    if (cached != null) {
                        log.info("Falling back to Redis cache for employee {}", id);
                        return cached;
                    }
                } catch (RuntimeException cacheEx) {
                    log.warn("Redis cache fallback read failed for employee {}", id, cacheEx);
                }
            }
            log.info("No cached employee found and Postgres is unavailable; returning 404 for {}", id);
            throw new EmployeeNotFoundException(id);
        }
    }

    // Updates both DB and forces the new value back into the cache
    @CachePut(value = "employees", key = "#id")
    public Employee updateEmployee(Long id, Employee employeeDetails) {
        try {
            Employee employee = getEmployeeById(id);
            employee.setName(employeeDetails.getName());
            employee.setEmail(employeeDetails.getEmail());
            employee.setDepartment(employeeDetails.getDepartment());
            return repository.save(employee);
        } catch (DataAccessException ex) {
            log.error("Postgres connectivity issue while updating employee {}", id, ex);
            throw new DatabaseConnectionException("Unable to update employee. Please check Postgres connectivity.", ex);
        }
    }

    // Deletes from DB and completely wipes it out of the Redis cache
    @CacheEvict(value = "employees", key = "#id")
    public void deleteEmployee(Long id) {
        try {
            Employee employee = getEmployeeById(id);
            repository.delete(employee);
        } catch (DataAccessException ex) {
            log.error("Postgres connectivity issue while deleting employee {}", id, ex);
            throw new DatabaseConnectionException("Unable to delete employee. Please check Postgres connectivity.", ex);
        }
    }
}