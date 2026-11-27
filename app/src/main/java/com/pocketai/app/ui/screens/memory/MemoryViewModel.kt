package com.pocketai.app.ui.screens.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MemoryFactEntity
import com.pocketai.app.data.repository.ChatRepository
import com.pocketai.app.data.repository.MemoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MemoryViewModel(
    private val memoryRepository: MemoryRepository,
    private val chatRepository: ChatRepository? = null
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("ALL")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    val chatMessages: StateFlow<List<ChatMessageEntity>> = combine(
        chatRepository?.messages ?: flowOf(emptyList()),
        _searchQuery
    ) { msgs, query ->
        if (query.isBlank()) msgs
        else msgs.filter {
            it.content.contains(query, ignoreCase = true) ||
                (it.toolName?.contains(query, ignoreCase = true) == true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryFactEntity>> = combine(
        memoryRepository.allFacts,
        _searchQuery,
        _selectedCategory
    ) { facts, query, category ->
        var list = facts
        if (category != "ALL") {
            list = list.filter { it.category.equals(category, ignoreCase = true) }
        }
        if (query.isNotBlank()) {
            list = list.filter {
                it.content.contains(query, ignoreCase = true) ||
                        it.key.contains(query, ignoreCase = true) ||
                        it.category.contains(query, ignoreCase = true)
            }
        }
        list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
    }

    fun addMemory(key: String, content: String, category: String) {
        viewModelScope.launch {
            memoryRepository.saveFact(key = key, content = content, category = category)
        }
    }

    fun deleteMemory(fact: MemoryFactEntity) {
        viewModelScope.launch {
            memoryRepository.deleteMemory(fact)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            memoryRepository.clearAll()
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch {
            chatRepository?.clearHistory()
        }
    }

    companion object {
        fun provideFactory(
            memoryRepository: MemoryRepository,
            chatRepository: ChatRepository? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MemoryViewModel(memoryRepository, chatRepository) as T
            }
        }
    }
}
