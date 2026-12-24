package com.simonrowe.chat;

import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

/**
 * Wraps Spring AI's own {@link ToolCallingManager} so that tool calls are counted.
 *
 * <p>Wrapping the auto-configured bean rather than building a replacement keeps everything Spring
 * AI puts in it: its per-turn tool call limits and confirmation policy arrived in 2.1, and a
 * copy of the 2.0 set-up would have left them out with nothing to say so.
 */
class ToolCallCountingPostProcessor implements BeanPostProcessor {

  private final ObjectProvider<ToolCallCounter> counter;

  /**
   * Creates the post-processor.
   *
   * @param counter the counter, looked up only when there is a manager to wrap, because a
   *     post-processor that takes an ordinary bean forces that bean to be created too early
   */
  ToolCallCountingPostProcessor(final ObjectProvider<ToolCallCounter> counter) {
    this.counter = counter;
  }

  @Override
  public Object postProcessAfterInitialization(final Object bean, final String beanName) {
    return bean instanceof ToolCallingManager manager
        ? new CountingToolCallingManager(manager, counter.getObject())
        : bean;
  }
}
