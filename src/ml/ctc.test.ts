import { expect, test } from 'vitest'
import { editDistance, greedy } from './ctc'

test('greedy collapses repeats and drops blanks', () => {
  expect(greedy([0, 1, 1, 0, 1, 2, 2, 0], ['∅', 'a', 'b'])).toEqual(['a', 'a', 'b'])
})
test('edit distance', () => {
  expect(editDistance([...'kitten'], [...'sitting'])).toBe(3)
  expect(editDistance([], ['x'])).toBe(1)
})
