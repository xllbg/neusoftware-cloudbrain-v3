import {test} from 'node:test'
import assert from 'node:assert/strict'
import {normalizeQuantity,validQuantity,calculateQuantity,sumQuantities} from '../src/modules/prescription/views/quantity.ts'

test('quantity input remains exact and accepts integers',()=>{
  assert.equal(normalizeQuantity('００７．０００'),'7')
  assert.equal(normalizeQuantity('.125'),'0.125')
  assert.equal(validQuantity('7'),true)
  assert.equal(validQuantity('0.000'),false)
  assert.equal(validQuantity('1.0001'),false)
})

test('small decimals and large totals do not lose precision',()=>{
  assert.equal(calculateQuantity('0.001','3','7'),'0.021')
  assert.equal(calculateQuantity('0.125','3','7'),'2.625')
  assert.equal(calculateQuantity('999999999','999999999','999999999'),null)
  assert.equal(sumQuantities(['999999999.999','999999999.999','0.002']),'2000000000')
  assert.equal(sumQuantities(['0.1','0.2']),'0.3')
  assert.equal(sumQuantities(['1','0']),null)
})
