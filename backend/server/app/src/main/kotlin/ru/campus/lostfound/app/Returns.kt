package ru.campus.lostfound.app

import io.grpc.Status
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.client.WorkflowClient
import io.temporal.client.WorkflowClientOptions
import io.temporal.client.WorkflowFailedException
import io.temporal.client.WorkflowOptions
import io.temporal.client.WorkflowServiceException
import io.temporal.common.RetryOptions
import io.temporal.failure.ApplicationFailure
import io.temporal.failure.TimeoutFailure
import io.temporal.serviceclient.WorkflowServiceStubs
import io.temporal.serviceclient.WorkflowServiceStubsOptions
import io.temporal.worker.WorkerFactory
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import ru.campus.lostfound.common.BusinessException
import ru.campus.lostfound.common.ErrorKind
import ru.campus.lostfound.lostfound.Post
import ru.campus.lostfound.lostfound.PostService
import java.sql.SQLException
import java.sql.SQLTransientException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val RETURN_QUEUE = "unifind-return"
private const val DOMAIN_FAILURE_PREFIX = "RETURN_DOMAIN_"
private const val RETRYABLE_STORAGE = "RETURN_RETRYABLE_STORAGE"

@WorkflowInterface
interface ReturnWorkflow {
    @WorkflowMethod(name = "ReturnWorkflow")
    fun complete(
        actor: String,
        postId: String,
        operationId: String,
    )
}

@ActivityInterface
interface ReturnActivity {
    fun persistReturn(
        actor: String,
        postId: String,
        operationId: String,
    )
}

class ReturnWorkflowImpl : ReturnWorkflow {
    private val activity =
        Workflow.newActivityStub(
            ReturnActivity::class.java,
            ActivityOptions
                .newBuilder()
                .setStartToCloseTimeout(Duration.ofSeconds(18))
                .setScheduleToCloseTimeout(Duration.ofSeconds(40))
                .setRetryOptions(
                    RetryOptions
                        .newBuilder()
                        .setInitialInterval(Duration.ofMillis(300))
                        .setMaximumInterval(Duration.ofSeconds(2))
                        .setMaximumAttempts(3)
                        .build(),
                ).build(),
        )

    override fun complete(
        actor: String,
        postId: String,
        operationId: String,
    ) {
        activity.persistReturn(actor, postId, operationId)
    }
}

class ReturnActivityImpl(
    private val posts: PostService,
) : ReturnActivity {
    override fun persistReturn(
        actor: String,
        postId: String,
        operationId: String,
    ) {
        try {
            posts.finish(UUID.fromString(actor), UUID.fromString(postId), returned = true, operationId = UUID.fromString(operationId))
        } catch (error: BusinessException) {
            if (error.code == "CONCURRENT_CHANGE") {
                throw ApplicationFailure.newFailure("База временно занята", RETRYABLE_STORAGE)
            }
            throw ApplicationFailure.newNonRetryableFailure(error.message, DOMAIN_FAILURE_PREFIX + error.kind.name, error.code)
        } catch (error: SQLException) {
            if (error is SQLTransientException || error.sqlState?.startsWith("08") == true || error.sqlState == "57014") {
                throw ApplicationFailure.newFailure("Временная ошибка базы", RETRYABLE_STORAGE)
            }
            log.error("Return write failed, SQL state={}", error.sqlState)
            throw ApplicationFailure.newNonRetryableFailure("Не удалось выполнить возврат", "RETURN_STORAGE_ERROR")
        } catch (error: RuntimeException) {
            log.error("Return activity failed, type={}", error.javaClass.simpleName)
            throw ApplicationFailure.newNonRetryableFailure("Не удалось выполнить возврат", "RETURN_INTERNAL")
        }
    }

    private companion object {
        val log = LoggerFactory.getLogger(ReturnActivityImpl::class.java)
    }
}

class TemporalReturns(
    private val posts: PostService,
    target: String,
    namespace: String,
) : AutoCloseable {
    private val service =
        WorkflowServiceStubs.newServiceStubs(
            WorkflowServiceStubsOptions
                .newBuilder()
                .setTarget(target)
                .setRpcTimeout(Duration.ofSeconds(4))
                .build(),
        )
    private val client = WorkflowClient.newInstance(service, WorkflowClientOptions.newBuilder().setNamespace(namespace).build())
    private val workers = WorkerFactory.newInstance(client)
    private val closed = AtomicBoolean()

    init {
        val worker = workers.newWorker(RETURN_QUEUE)
        worker.registerWorkflowImplementationTypes(ReturnWorkflowImpl::class.java)
        worker.registerActivitiesImplementations(ReturnActivityImpl(posts))
        workers.start()
    }

    suspend fun execute(
        actor: UUID,
        postId: UUID,
    ): Post {
        val operationId = UUID.randomUUID().toString()
        try {
            withTimeoutOrNull(30_000) {
                val workflow =
                    runInterruptible(Dispatchers.IO) {
                        val options =
                            WorkflowOptions
                                .newBuilder()
                                .setTaskQueue(RETURN_QUEUE)
                                .setWorkflowId("return-$operationId")
                                .setWorkflowExecutionTimeout(Duration.ofSeconds(45))
                                .build()
                        client.newUntypedWorkflowStub("ReturnWorkflow", options).also {
                            it.start(actor.toString(), postId.toString(), operationId)
                        }
                    }
                workflow.getResultAsync(Void::class.java).await()
                true
            } ?: throw timeout()
        } catch (error: WorkflowFailedException) {
            val cause = generateSequence<Throwable>(error) { it.cause }
            val failures = cause.toList()
            val domain = failures.filterIsInstance<ApplicationFailure>().firstOrNull()
            if (domain != null && domain.type.startsWith(DOMAIN_FAILURE_PREFIX)) {
                val kind = ErrorKind.valueOf(domain.type.removePrefix(DOMAIN_FAILURE_PREFIX))
                throw BusinessException(kind, domain.details.get(0, String::class.java), domain.originalMessage)
            }
            if (failures.any { it is TimeoutFailure }) throw timeout()
            if (domain?.type == RETRYABLE_STORAGE) {
                throw BusinessException(ErrorKind.UNAVAILABLE, "RETURN_STORAGE_UNAVAILABLE", "База возвратов временно недоступна")
            }
            throw BusinessException(ErrorKind.UPSTREAM, "RETURN_FAILED", "Не удалось выполнить возврат")
        } catch (error: WorkflowServiceException) {
            if (Status.fromThrowable(error).code == Status.Code.DEADLINE_EXCEEDED) throw timeout()
            throw BusinessException(ErrorKind.UNAVAILABLE, "RETURN_UNAVAILABLE", "Сервис выполнения возвратов недоступен")
        }
        return withContext(Dispatchers.IO) { posts.get(postId) }
    }

    private fun timeout() = BusinessException(ErrorKind.TIMEOUT, "RETURN_TIMEOUT", "Возврат не завершился вовремя. Проверьте текущее состояние объявления")

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        workers.shutdown()
        workers.awaitTermination(15, TimeUnit.SECONDS)
        if (!workers.isTerminated) {
            workers.shutdownNow()
            workers.awaitTermination(5, TimeUnit.SECONDS)
        }
        service.shutdownNow()
    }
}
