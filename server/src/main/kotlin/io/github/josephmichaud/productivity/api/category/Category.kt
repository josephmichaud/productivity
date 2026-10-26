package io.github.josephmichaud.productivity.api.category

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "categories")
class Category(
    var categoryKey: String,
    var name: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var categoryId: Int? = null

    // Only ever changed by the claim query in TicketService, never through this entity
    @Column(insertable = false, updatable = false)
    var nextTicketNumber: Int = 1
}
