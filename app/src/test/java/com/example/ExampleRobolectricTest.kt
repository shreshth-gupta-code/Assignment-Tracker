package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.Assignment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Assignment Tracker", appName)
  }

  @Test
  fun `test auto-delete completed old assignments`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = AppDatabase.getDatabase(context)
    val dao = db.assignmentDao()

    val currentTime = System.currentTimeMillis()
    val thirtyDaysInMs = 30 * 24 * 60 * 60 * 1000L

    // Create three assignments:
    // 1. Pending (should not be deleted)
    // 2. Completed, 40 days old (should be deleted)
    // 3. Completed, 10 days old (should not be deleted)
    val task1 = Assignment(
      id = 101,
      name = "Pending Old Task",
      description = "Desc",
      deadline = currentTime - thirtyDaysInMs - 100000L,
      isCompleted = false
    )
    val task2 = Assignment(
      id = 102,
      name = "Completed Old Task",
      description = "Desc",
      deadline = currentTime - thirtyDaysInMs - 100000L,
      isCompleted = true
    )
    val task3 = Assignment(
      id = 103,
      name = "Completed New Task",
      description = "Desc",
      deadline = currentTime - 100000L,
      isCompleted = true
    )

    dao.insertAssignment(task1)
    dao.insertAssignment(task2)
    dao.insertAssignment(task3)

    // Run auto-delete older than 30 days
    dao.deleteCompletedOlderThan(currentTime, thirtyDaysInMs)

    val remaining = dao.getCompletedAssignmentsList()
    assertEquals(1, remaining.size)
    assertEquals(103L, remaining[0].id) // Only task3 (Completed New Task) should remain in completed list

    // Verify task1 is still there because it's pending
    val pending = dao.getPendingAssignmentsList()
    assertEquals(1, pending.size)
    assertEquals(101L, pending[0].id)
  }

  @Test
  fun `test repeat assignment storage and deadlines`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = AppDatabase.getDatabase(context)
    val dao = db.assignmentDao()

    val currentTime = System.currentTimeMillis()
    val repeatTask = Assignment(
      id = 201,
      name = "Daily Repeated Task",
      description = "Desc",
      deadline = currentTime,
      hasRepeat = true,
      repeatDeadline = currentTime + 24 * 60 * 60 * 1000L,
      isCompleted = false
    )
    dao.insertAssignment(repeatTask)

    val fetched = dao.getAssignmentById(201)
    org.junit.Assert.assertNotNull(fetched)
    assertEquals(true, fetched?.hasRepeat)
    assertEquals(currentTime + 24 * 60 * 60 * 1000L, fetched?.repeatDeadline)
  }
}
