package br.com.agendafacil.repository;

import br.com.agendafacil.domain.Appointment;
import br.com.agendafacil.domain.AppointmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    @Query("""
            select a from Appointment a
            where a.status = :status
              and a.startTime < :end
              and a.endTime > :start
            order by a.startTime
            """)
    List<Appointment> findOverlapping(@Param("status") AppointmentStatus status,
                                      @Param("start") LocalDateTime start,
                                      @Param("end") LocalDateTime end);

    List<Appointment> findAllByOrderByStartTimeAsc();

    List<Appointment> findByStatusOrderByStartTimeAsc(AppointmentStatus status);
}
