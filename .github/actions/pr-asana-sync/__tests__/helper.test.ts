import {describe, expect, it} from '@jest/globals'
import {findAsanaTaskId} from '../src/helper'

const url = (id: string): string =>
  `https://app.asana.com/1/137249556945/project/1/task/${id}`

describe('findAsanaTaskId', () => {
  it('reads an Asana: line', () => {
    expect(findAsanaTaskId(`Asana: ${url('111')}\n\n### Description`)).toBe(
      '111'
    )
  })

  it('reads a Task/Issue URL: line', () => {
    expect(findAsanaTaskId(`Task/Issue URL: ${url('222')}\nCC:`)).toBe('222')
  })

  it('skips an empty Asana: line above a filled Task/Issue URL: line', () => {
    expect(findAsanaTaskId(`Asana:\nTask/Issue URL: ${url('333')}`)).toBe('333')
  })

  it('takes the first line carrying a link when both are filled', () => {
    expect(
      findAsanaTaskId(`Asana: ${url('444')}\nTask/Issue URL: ${url('555')}`)
    ).toBe('444')
  })

  it('reads a legacy /0/ link', () => {
    expect(
      findAsanaTaskId('Task/Issue URL: https://app.asana.com/0/12/34/f')
    ).toBe('34')
    expect(
      findAsanaTaskId('Task/Issue URL: https://app.asana.com/0/12/34')
    ).toBe('34')
  })

  it('returns undefined without a task link', () => {
    expect(findAsanaTaskId('Asana:\nTask/Issue URL:\n')).toBeUndefined()
    expect(findAsanaTaskId('See https://app.asana.com/0/1/2')).toBeUndefined()
  })
})
