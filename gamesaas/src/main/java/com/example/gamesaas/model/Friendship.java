package com.example.gamesaas.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(
        name = "friendships",
        uniqueConstraints = @UniqueConstraint(columnNames = {"requester_id", "addressee_id"})
)
@Getter
@Setter
@NoArgsConstructor
public class Friendship
{
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="requester_id", nullable=false)
    private User requester;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="addressee_id", nullable=false)
    private User addressee;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=16)
    private FriendshipStatus status=FriendshipStatus.PENDING;

    @Column(nullable=false, updatable=false)
    private Instant createdAt=Instant.now();

    public Friendship(User requester, User addressee, FriendshipStatus status)
    {
        this.requester=requester;
        this.addressee=addressee;
        this.status=status;
    }
}
