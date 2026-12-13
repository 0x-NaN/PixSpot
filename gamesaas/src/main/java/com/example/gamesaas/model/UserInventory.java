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

import java.time.Instant;

@Entity
@Table(name="user_inventory")
@Getter
@Setter
@NoArgsConstructor
public class UserInventory
{
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="owner_id", nullable=false)
    private User owner;

    @Column(nullable=false, length=40)
    private String itemKey;

    @Column(nullable=false, length=40)
    private String giftedByUsername;

    @Column
    private Long placedRoomId;

    @Column(nullable=false, updatable=false)
    private Instant createdAt=Instant.now();

    public UserInventory(User owner, String itemKey, String giftedByUsername)
    {
        this.owner=owner;
        this.itemKey=itemKey;
        this.giftedByUsername=giftedByUsername;
    }
}
