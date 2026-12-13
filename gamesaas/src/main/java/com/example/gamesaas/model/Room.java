package com.example.gamesaas.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;

@Entity
@DynamicUpdate
@Table(name="rooms")
@Getter
@Setter
@NoArgsConstructor
public class Room
{
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @Column(nullable=false, length=60)
    private String name;

    @Column(nullable=false, unique=true, length=8)
    private String code;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="host_id", nullable=false)
    private User host;

    @Column(nullable=false)
    private int maxMembers=8;

    //dimensions
    @Column(nullable=false, updatable=false)
    private Instant createdAt=Instant.now();

    @Column(nullable=false)
    private int gridWidth=24;

    @Column(nullable=false)
    private int gridHeight=16;

    @Column(columnDefinition="TEXT", nullable = false)
    private String layoutJson="[]";

    @Column(length=80)
    private String lightingZone;

    private Instant lightsOnUntil;

    public Room(String name, String code, User host, int maxMembers)
    {
        this.name=name;
        this.code=code;
        this.host=host;
        this.maxMembers=maxMembers;
    }
}
